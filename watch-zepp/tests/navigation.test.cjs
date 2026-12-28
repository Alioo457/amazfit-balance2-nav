const { test } = require('node:test')
const assert = require('node:assert/strict')
const { readFileSync } = require('node:fs')
const { runInNewContext } = require('node:vm')

// Run the actual Zepp handlers with the platform imports stubbed on Node.
function load(module, mocks = {}) {
  const source = readFileSync(__dirname + '/../' + module + '/index.js', 'utf8')
  const identity = value => value
  return runInNewContext(source.replace(/^import [^']+'[^']+'\r?$/gm, ''), {
    BasePage: identity, Page: identity, AppSideService: identity, BaseSideService: identity,
    getText: identity, ...mocks
  })
}

test('active navigation polls within one second including the BLE round trip', async () => {
  let now = 0
  let next
  const page = load('page', {
    Date: { now: () => now },
    setTimeout(fn, delay) { next = { fn, delay }; return 1 },
    clearTimeout() {}
  })
  const starts = []
  page.request = async () => {
    starts.push(now)
    now += 400
    return { ok: true, data: { active: true, mapSeq: 1 } }
  }
  page.updateUI = () => {}
  page.fetchNav()
  await new Promise(setImmediate)
  now += next.delay
  next.fn()
  assert.equal(starts[1], 650)
})

test('when BLE becomes free immediately transfer the newest available frame', async () => {
  let seq = 1
  const side = load('app-side', { fetch: async () => ({ body: { mapSeq: seq } }) })
  const downloads = []
  let finish
  side.download = url => {
    downloads.push(Number(url.split('?v=')[1]))
    const task = {}
    queueMicrotask(() => task.onSuccess())
    return task
  }
  side.convert = async () => {}
  side.sendFile = () => ({ on(name, callback) { finish = callback } })
  for (seq of [1, 2, 3]) {
    await side.handleGetNav(() => {}, 0, 16, -1)
    await new Promise(setImmediate)
  }
  assert.deepEqual(downloads, [1])
  finish({ data: { readyState: 'transferred' } })
  assert.deepEqual(downloads, [1, 3])
})


test('zoom while a poll is outstanding sends one immediate follow-up, sleep keeps its delay', async () => {
  let next, resolve
  const page = load('page', {
    setTimeout(fn, delay) { next = { fn, delay }; return 1 },
    clearTimeout() {}
  })
  const zooms = []
  page.request = req => {
    zooms.push(req.zoom)
    return new Promise(done => { resolve = done })
  }
  page.updateUI = () => {}
  page.fetchNav()
  page.changeZoom(1)
  page.changeZoom(1)
  page.fetchNav()
  assert.deepEqual(zooms, [16])
  resolve({ ok: true, data: { active: true } })
  await new Promise(setImmediate)
  assert.ok(next.delay <= 100)
  next.fn()
  assert.deepEqual(zooms, [16, 18])
  page.state.isScreenSleeping = true
  resolve({ ok: true, data: { active: true, autoScreenOff: true } })
  await new Promise(setImmediate)
  assert.equal(next.delay, 2000)
})

test('late transfer callbacks cannot cancel a newer job or enqueue extra frames', async () => {
  let now = 1, seq
  const side = load('app-side', {
    Date: { now: () => now }, fetch: async () => ({ body: { mapSeq: seq, routePoints: [[1,2]] } })
  })
  const sent = []
  side.download = () => {
    const task = {}
    queueMicrotask(() => task.onSuccess())
    return task
  }
  side.convert = async () => {}
  side.sendFile = (_, params) => ({ on(_, done) { sent.push({ params, done }) } })
  async function poll(n, ack = 0, epoch = 0) {
    seq = n
    let points
    await side.handleGetNav((_, res) => { points = res.data.routePoints }, ack, 16, -1, epoch)
    await new Promise(setImmediate)
    return points.length
  }
  assert.equal(await poll(1), 1)
  now += 13000
  await poll(2)
  const success = { data: { readyState: 'transferred' } }
  sent[0].done(success)
  await poll(3)
  assert.equal(sent.length, 2)
  sent[1].done(success)
  await new Promise(setImmediate)
  assert.equal(sent[2].params.seq, '3')
  sent[2].done(success)
  now += 4000
  assert.equal(await poll(3, 3, Number(sent[2].params.epoch)), 0)
  assert.equal(sent.length, 3)
  await poll(1, 3, Number(sent[2].params.epoch))
  assert.ok(Number(sent[3].params.epoch) > Number(sent[2].params.epoch))
})

test('watch ignores duplicate and stale files but accepts restarted navigation', () => {
  const page = load('page')
  const shown = []
  page.state.widgets.mapImg = {}
  page.showMapImage = path => shown.push(path)
  for (const [epoch, seq] of [[10, 3], [10, 2], [10, 3], [11, 1], [10, 4]]) {
    page.onReceivedFile({
      params: { type: 'map', seq: String(seq), epoch: String(epoch) },
      filePath: epoch + '-' + seq,
      on(_, cb) { cb({ data: { readyState: 'transferred' } }) }
    })
  }
  assert.deepEqual(shown, ['10-3', '11-1'])
})

test('navigation haptics use one event per step, wake for 10s and honor settings', () => {
  const pulses = [], timers = new Map(), lights = []
  let id = 0
  const page = load('page', {
    VIBRATOR_SCENE_DURATION_LONG: 10, VIBRATOR_SCENE_SHORT_STRONG: 3,
    VIBRATOR_SCENE_SHORT_MIDDLE: 2, VIBRATOR_SCENE_SHORT_LIGHT: 1,
    setTimeout(fn, ms) { timers.set(++id, {fn, ms}); return id },
    clearTimeout(key) { timers.delete(key) }
  })
  page.state.vibrator = { start({mode}) { pulses.push(mode) }, stop() {} }
  page.keepScreenAwake = ms => lights.push(ms)
  function apply(key, strength = 3, enabled = true) {
    page.applyWatchControls({ active: true, watchAlert: key, vibrationStrength: strength, vibrationEnabled: enabled })
  }
  function drain() {
    const durations = []
    for (const [key, timer] of timers) {
      durations.push(timer.ms)
      timers.delete(key)
      timer.fn()
    }
    return durations
  }
  apply('turn:a')
  apply('turn:a')
  assert.deepEqual(drain(), [1000])
  apply('turn:b', 1)
  assert.deepEqual(drain(), [400])
  apply('off:c', 2)
  assert.deepEqual(drain(), [650, 280, 650])
  apply('arrive:d')
  assert.deepEqual(drain(), [1000, 280, 120, 280, 1000])
  apply('turn:e', 3, false)
  apply('turn:e')
  apply('speed:f')
  page.applyWatchControls({active:true, overspeed:true, wakeAlert:true})
  assert.deepEqual(pulses, [10,10,10,10,10,3,10])
  assert.deepEqual(lights, [10000,10000,10000,10000])
  apply('off:g')
  apply('off:g', 3, false)
  assert.equal(timers.size,0)
})

test('phone zoom commands apply once and are acknowledged without resetting watch input', async () => {
  const page = load('page')
  page.applyWatchControls({ phoneZoomId: 100, zoom: 17 })
  assert.equal(page.state.zoom, 17)
  page.state.zoom = 18
  page.applyWatchControls({ phoneZoomId: 100, zoom: 17 })
  assert.equal(page.state.zoom, 18)
  page.applyWatchControls({ phoneZoomId: 101, zoom: 16 })
  assert.equal(page.state.zoom, 16)
  let url
  const side = load('app-side', { fetch: async opts => { url = opts.url; return { body: {} } } })
  await side.handleGetNav(()=>{},0,16,-1,0,page.state.phoneZoomId)
  assert.match(url,/zoom=16&phoneZoomId=101/)
})

test('always-on is immediate, renewed and released in both watch layouts', () => {
  for (const compact of [true, false]) {
    let now = 100000
    const calls = []
    const page = load('page', { Date: {now: () => now} })
    page.state.compact = compact
    page.keepScreenAwake = ms => calls.push(ms)
    page.allowScreenOff = () => calls.push('reset')
    const active = {active: true, autoScreenOff: false}
    page.updateScreenPolicy({active: true})
    page.applyWatchControls({...active, watchAlert:'turn:1'})
    now += 29000
    page.updateScreenPolicy(active)
    assert.deepEqual(calls,[60000])
    now += 1000
    page.updateScreenPolicy(active)
    assert.deepEqual(calls,[60000,60000])
    page.updateScreenPolicy({active:false})
    assert.equal(calls.at(-1),'reset')
    page.updateScreenPolicy({...active, autoScreenOff:true})
    assert.equal(page.state.isScreenSleeping,true)
    page.updateScreenPolicy(active)
    assert.equal(page.state.isScreenSleeping,false)
    assert.equal(calls.at(-1),60000)
    page.onHide()
    page.updateScreenPolicy(active)
    assert.equal(calls.at(-1),'reset')
  }
})

test('zoom reaches the watch within one file transfer when Android still reports the old frame', async () => {
  let now = 10000
  const start = now
  const events = []
  const fileMs = 2400
  const renderMs = 140
  const after = (fn, delay) => events.push({ fn, at: now + delay })
  const clock = { Date: { now: () => now }, setTimeout: after, clearTimeout() {} }
  const page = load('page', clock)
  const side = load('app-side', { ...clock, fetch: async () => {
    const ready = now >= start + 100 + renderMs
    return { body: { active: true, zoom: ready ? 17 : 16, mapZoom: ready ? 17 : 16,
      mapSeq: ready ? 3 : 2, northUp: false, mapNorthUp: false } }
  } })
  const sent = []
  page.state.mapSeq = 1
  page.state.widgets.mapImg = {}
  page.showMapImage = () => {}
  page.updateUI = () => {}
  page.request = req => new Promise(resolve => side.onRequest(req, (_, data) => resolve(data)))
  side.download = () => {
    const task = {}
    after(() => task.onSuccess(), 0)
    return task
  }
  side.convert = async () => {}
  side.sendFile = (_, params) => ({ on(_, done) {
    sent.push([params.seq, now - start])
    after(() => {
      const event = {data:{readyState:'transferred'}}
      page.onReceivedFile({ params, filePath:'map', on(_,cb){ cb(event) } })
      done(event)
    }, fileMs)
  } })
  page.changeZoom(1)
  while (events.length && now - start < 12000 && page.state.mapSeq !== 3) {
    events.sort((a,b) => a.at - b.at)
    const e = events.shift()
    now = e.at
    e.fn()
    await new Promise(setImmediate)
  }
  assert.equal(page.state.mapSeq, 3)
  assert.ok(now - start <= fileMs + 500, 'zoom latency ' + (now-start) + 'ms, [frame,startMs] ' + JSON.stringify(sent))
})

test('turn during conversion discards obsolete heading and follows the newest frame', async () => {
  let body = { active:true, mapSeq:1, zoom:16, mapZoom:16, heading:359, mapHeading:1 }
  const side = load('app-side', { fetch: async () => ({ body }) })
  const sent = [], conversions = []
  side.download = () => {
    const task = {}
    queueMicrotask(() => task.onSuccess())
    return task
  }
  side.convert = () => new Promise(resolve => conversions.push(resolve))
  side.sendFile = (_, params) => ({ on() { sent.push(params.seq) } })
  async function poll() {
    await side.handleGetNav(()=>{},0,16,-1)
    await new Promise(setImmediate)
  }
  await poll()
  body = { ...body, mapSeq:2, heading:91, mapHeading:91 }
  await poll()
  conversions.shift()()
  await new Promise(setImmediate)
  assert.deepEqual(sent, [])
  conversions.shift()()
  await new Promise(setImmediate)
  assert.deepEqual(sent, ['2'])
})

test('a slow BLE transfer switches to fewer pixels, then recovers on a fast link', async () => {
  let now = 0, seq, done
  const urls = []
  const side = load('app-side', {
    Date: {now:()=>now}, fetch: async () => ({body:{mapSeq:seq, mapZoom:16, zoom:16}})
  })
  side.download = url => {
    urls.push(url)
    const task = {}
    queueMicrotask(() => task.onSuccess())
    return task
  }
  side.convert = async () => {}
  side.sendFile = () => ({on(_, cb) { done = cb }})
  for (seq of [1,2,3]) {
    await side.handleGetNav(()=>{},0,16,-1)
    await new Promise(setImmediate)
    now += seq === 1 ? 2400 : 400
    done({data:{readyState:'transferred'}})
  }
  assert.doesNotMatch(urls[0], /size=240/)
  assert.match(urls[1], /size=240/)
  assert.doesNotMatch(urls[2], /size=240/)
})

test('idle zoom still works if the compass moved since the last render', async () => {
  const body = {active:false, zoom:17, mapZoom:17, mapSeq:8, heading:120, mapHeading:10}
  const side = load('app-side', {fetch: async () => ({body})})
  let url
  side.download = value => { url = value; return {} }
  await side.handleGetNav(()=>{},7,17,-1)
  assert.match(url, /map.png[?]seq=8$/)
})

test('a second zoom supersedes a scheduled phone-only retry', async () => {
  let retry, calls = 0, url
  const side = load('app-side', {
    setTimeout(fn) { retry = fn },
    fetch: async () => {
      const zoom = ++calls === 1 ? 16 : 18
      return {body:{active:true, mapSeq:calls, mapZoom:zoom, zoom}}
    }
  })
  side.download = value => { url = value; return {} }
  await side.handleGetNav(()=>{},0,17,-1)
  await side.handleGetNav(()=>{},0,18,-1)
  await retry()
  assert.equal(calls,2)
  assert.match(url, /map.png[?]seq=2$/)
})
