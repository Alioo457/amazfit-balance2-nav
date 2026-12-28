import { BaseSideService } from '@zeppos/zml/base-side'

const LOCAL_NAV_URL = 'http://127.0.0.1:8765/nav'
const LOCAL_MAP_URL = 'http://127.0.0.1:8765/map.png'

let transfer = null
let pendingSeq = 0
let lastSeq = 0
let sentSeq = 0
let sentAt = 0
let epoch = 0
let mapSlot = 0
let requestId = 0

function resetStream() {
  transfer = null
  pendingSeq = 0
  lastSeq = 0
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

        const seq = Number(body.mapSeq) || 0
        // A restarted Android service begins counting from zero again.
        if (seq < lastSeq) resetStream()
        lastSeq = seq
        const sameStream = watchEpoch === epoch
        // The vector fallback is unused once a bitmap has been displayed.
        if (watchMapSeq > 0 && sameStream && body.routePoints) body.routePoints = []
        res(null, { ok: true, data: body })

        const now = Date.now()
        if (transfer && now - transfer.started >= 12000) {
          transfer = null
          pendingSeq = 0
        }
        if (!seq || (sameStream && watchMapSeq >= seq)) return
        if (transfer) {
          if (seq > transfer.seq) pendingSeq = seq
          return
        }
        // Allow an acknowledgement to arrive before retrying a delivered file.
        if (seq !== sentSeq || now - sentAt >= 3000) this.pushMapToWatch(seq)
      } catch (err) {
        if (current !== requestId) return
        const msg = err && err.message ? err.message : String(err)
        res(null, {
          ok: false,
          error: 'PHONE_ERROR: ' + msg.slice(0, 26)
        })
      }
    },

    pushMapToWatch(seq) {
      const job = { seq, started: Date.now() }
      transfer = job
      const finish = (success) => {
        if (transfer !== job) return
        if (success) {
          sentSeq = seq
          sentAt = Date.now()
        }
        transfer = null
        const next = pendingSeq
        pendingSeq = 0
        if (next > seq) this.pushMapToWatch(next)
      }
      mapSlot = (mapSlot + 1) % 2
      const rawName = 'navmap_' + mapSlot + '.png'
      const rawPath = 'data://download/' + rawName
      const tgaPath = 'data://download/navmap_' + mapSlot + '_c.png'

      let task
      try {
        task = this.download(LOCAL_MAP_URL + '?v=' + seq, {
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
          await this.convert({ filePath: rawPath, targetFilePath: tgaPath })
          if (transfer !== job) return
          const sendTask = this.sendFile(tgaPath, {
            type: 'map', seq: String(seq), epoch: String(epoch)
          })
          sendTask.on('change', (e) => {
            const st = e && e.data ? e.data.readyState : ''
            if (st === 'transferred') finish(true)
            else if (st === 'error' || st === 'canceled') finish(false)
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
