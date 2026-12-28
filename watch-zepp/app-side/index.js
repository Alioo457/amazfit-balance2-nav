import { BaseSideService } from '@zeppos/zml/base-side'

const LOCAL_NAV_URL = 'http://127.0.0.1:8765/nav'
const LOCAL_MAP_URL = 'http://127.0.0.1:8765/map.png'

let transfer = null
let pending = null
let lastSeq = 0
let sentSeq = 0
let sentAt = 0
let epoch = 0
let mapSlot = 0
let requestId = 0
let compact = false

function angleGap(a, b) {
  return Math.abs((a - b + 540) % 360 - 180)
}

function wrongView(frame, zoom, north, heading) {
  return frame.mapZoom !== undefined &&
    (frame.mapZoom !== zoom || frame.mapNorthUp !== north ||
      (typeof heading === 'number' && angleGap(frame.mapHeading, heading) >= 25))
}

function resetStream() {
  transfer = null
  pending = null
  lastSeq = 0
  compact = false
  sentSeq = 0
  epoch = Math.max(epoch + 1, Date.now())
}

AppSideService(
  BaseSideService({
    onInit() {
      console.log('Amazfit Nav Side Service initialized')
      requestId++
      resetStream()
    },

    onRequest(req, res) {
      if (req && req.method === 'GET_NAV') {
        const watchMapSeq = typeof req.mapSeq === 'number' ? req.mapSeq : -1
        const zoom = typeof req.zoom === 'number' ? req.zoom : 16
        const northUp = req.northUp === 0 || req.northUp === 1 ? req.northUp : -1
        this.handleGetNav(res, watchMapSeq, zoom, northUp, req.mapEpoch, req.phoneZoomId)
      } else {
        res(null, { ok: false, error: 'Unknown method' })
      }
    },

    async handleGetNav(res, watchMapSeq, zoom, northUp, watchEpoch, phoneZoomId) {
      const current = ++requestId
      try {
        const northParam = northUp === 0 || northUp === 1 ? '&northUp=' + northUp : ''
        const response = await fetch({
          url: LOCAL_NAV_URL + '?zoom=' + zoom + northParam + '&phoneZoomId=' + (Number(phoneZoomId) || 0),
          method: 'GET'
        })

        if (current !== requestId) return
        if (response.status && response.status >= 400) {
          res(null, { ok: false, error: 'HTTP ' + response.status })
          return
        }

        let body = null
        if (typeof response.body === 'string') {
          body = JSON.parse(response.body)
        } else if (response.body && typeof response.body === 'object') {
          body = response.body
        }

        if (!body) {
          res(null, { ok: false, error: 'EMPTY_PHONE_RESPONSE' })
          return
        }

        // Reply to the watch immediately. Any follow-ups run over phone loopback only.
        if (watchMapSeq > 0 && watchEpoch === epoch && body.mapSeq >= lastSeq && body.routePoints) body.routePoints = []
        res(null, { ok: true, data: body })
        this.offerMap(body, { current, zoom, northUp, phoneZoomId, watchEpoch, watchMapSeq }, 0)
      } catch (err) {
        if (current !== requestId) return
        const msg = err && err.message ? err.message : String(err)
        res(null, {
          ok: false,
          error: 'PHONE_ERROR: ' + msg.slice(0, 26)
        })
      }
    },

    offerMap(body, req, attempt) {
      const seq = Number(body.mapSeq) || 0
      if (seq < lastSeq) resetStream()
      lastSeq = seq
      const now = Date.now()
      if (transfer && now - transfer.started >= 12000) {
        transfer = null
        pending = null
      }

      // The HTTP response can precede the UI thread applying a watch command.
      // An unacknowledged phone button press takes priority over the watch zoom.
      const phoneOverride = body.phoneZoomId && body.phoneZoomId !== req.phoneZoomId
      const zoom = phoneOverride ? body.zoom : req.zoom
      const north = req.northUp === -1 ? body.northUp : req.northUp === 1
      // Idle mode does not render heading updates. Do not block an idle zoom.
      const heading = body.active ? body.heading : undefined
      const stale = wrongView(body, zoom, north, heading)
      if (transfer && wrongView(transfer.frame, zoom, north, heading)) {
        transfer.obsolete = true
      }
      if (stale) {
        pending = null
        // Bound retries so a failed renderer cannot monopolise the side service.
        if (attempt < 3) {
          setTimeout(async () => {
            if (req.current !== requestId) return
            try {
              const result = await fetch({ url: LOCAL_NAV_URL, method: 'GET' })
              if (req.current !== requestId || result.status >= 400) return
              const next = typeof result.body === 'string' ? JSON.parse(result.body) : result.body
              if (next) this.offerMap(next, req, attempt + 1)
            } catch (err) { /* Normal polling will retry. */ }
          }, 100)
        }
        return
      }
      if (!seq || (req.watchEpoch === epoch && req.watchMapSeq >= seq)) return
      if (transfer) {
        if (seq > transfer.seq) pending = { seq, frame: body }
        return
      }
      if (seq !== sentSeq || now - sentAt >= 3000) this.pushMapToWatch(seq, body)
    },

    pushMapToWatch(seq, frame) {
      const job = { seq, frame, started: Date.now() }
      transfer = job
      const finish = (success) => {
        if (transfer !== job) return
        if (success) {
          sentSeq = seq
          sentAt = Date.now()
        }
        transfer = null
        const next = pending
        pending = null
        if (next && next.seq > seq) this.pushMapToWatch(next.seq, next.frame)
      }
      mapSlot = (mapSlot + 1) % 2
      const rawName = 'navmap_' + mapSlot + '.png'
      const rawPath = 'data://download/' + rawName
      const tgaPath = 'data://download/navmap_' + mapSlot + '_c.png'

      let task
      try {
        const query = frame.mapZoom === undefined ? '?v=' + seq : '?seq=' + seq
        task = this.download(LOCAL_MAP_URL + query + (compact ? '&size=240' : ''), {
          filePath: rawName,
          timeout: 5000
        })
      } catch (err) {
        finish(false)
        return
      }
      task.onSuccess = async () => {
        if (transfer !== job) return
        try {
          if (job.obsolete) return finish(false)
          await this.convert({ filePath: rawPath, targetFilePath: tgaPath })
          if (transfer !== job) return
          if (job.obsolete) return finish(false)
          const sent = Date.now()
          const sendTask = this.sendFile(tgaPath, {
            type: 'map', seq: String(seq), epoch: String(epoch)
          })
          sendTask.on('change', (e) => {
            const st = e && e.data ? e.data.readyState : ''
            if (transfer !== job) return
            if (st === 'transferred') {
              // Different thresholds prevent oscillation when changing image size.
              const elapsed = Date.now() - sent
              if (elapsed >= 1500) compact = true
              else if (elapsed < 550) compact = false
              finish(true)
            } else if (st === 'error' || st === 'canceled') finish(false)
          })
        } catch (err) {
          finish(false)
        }
      }
      task.onFail = () => finish(false)
    },

    onRun() {},

    onDestroy() {
      requestId++
      resetStream()
    }
  })
)
