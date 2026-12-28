import { BasePage } from '@zeppos/zml/base-page'
import { createWidget, deleteWidget, widget, align, prop, event } from '@zos/ui'
import { rmSync } from '@zos/fs'
import { getDeviceInfo } from '@zos/device'
import {
  setPageBrightTime,
  resetPageBrightTime,
  pauseDropWristScreenOff,
  resetDropWristScreenOff,
  setWakeUpRelaunch
} from '@zos/display'
import {
  Vibrator, HeartRate, VIBRATOR_SCENE_DURATION_LONG,
  VIBRATOR_SCENE_SHORT_LIGHT, VIBRATOR_SCENE_SHORT_MIDDLE, VIBRATOR_SCENE_SHORT_STRONG
} from '@zos/sensor'
import {
  onKey, offKey, onDigitalCrown, offDigitalCrown,
  KEY_HOME, KEY_SHORTCUT, KEY_UP, KEY_DOWN, KEY_EVENT_CLICK
} from '@zos/interaction'
import { getText } from '@zos/i18n'

const chinese = getText('nav_language') === 'zh-Hans'

function tr(original, zh) {
  return chinese ? zh : original
}

function vehicleName(value) {
  if (!chinese) return value
  switch (value) {
    case 'Motor': return '摩托车'
    case 'Mobil': return '驾车'
    case 'Sepeda': return '骑行'
    case 'Jalan': return '步行'
    case 'Bus': return '公交'
    case 'Hiking': return '徒步'
    case 'Nav': return '导航'
    default: return value
  }
}

let SCREEN_W = 480
let SCREEN_H = 480
try {
  const info = getDeviceInfo()
  if (info && info.width > 0) SCREEN_W = info.width
  if (info && info.height > 0) SCREEN_H = info.height
} catch (e) {}

const IS_SQUARE = SCREEN_W !== SCREEN_H
function s(v) {
  return Math.round((v * SCREEN_W) / 480)
}

function formatDistance(meters) {
  if (meters === null || meters === undefined || isNaN(meters)) return '--'
  if (meters >= 1000) {
    return (meters / 1000).toFixed(1) + ' km'
  }
  return Math.round(meters) + ' m'
}

function formatEta(seconds) {
  if (seconds === null || seconds === undefined || isNaN(seconds) || seconds <= 0) {
    return '--'
  }
  const mins = Math.max(1, Math.round(seconds / 60))
  if (mins >= 60) {
    const h = Math.floor(mins / 60)
    const m = mins % 60
    return h + tr('j ', '时') + m + tr('m', '分')
  }
  return mins + tr(' mnt', '分')
}

function gradeColorHex(gradeCode) {
  if (gradeCode >= 4) return 0xff453a // Very steep (>11%) - Red
  if (gradeCode === 3) return 0xff9f0a // Steep (6-11%) - Orange
  if (gradeCode === 2) return 0xffd60a // Moderate (2-6%) - Yellow
  return 0x30d158 // Easy / Descent - Green
}

function drawManeuverIcon(canvas, maneuver, isTrail) {
  if (!canvas) return
  const sz = s(52)
  canvas.clear({ x: 0, y: 0, w: sz, h: sz })

  const COLOR = isTrail ? 0xffffff : 0x00ff88
  const YELLOW = 0xffc107
  canvas.setPaint({ color: COLOR, line_width: Math.max(4, s(6)) })

  if (maneuver === 'idle') {
    canvas.drawCircle({ center_x: s(26), center_y: s(26), radius: s(8), color: 0x00e5ff })
    return
  }
  if (maneuver === 'arrive') {
    canvas.setPaint({ color: YELLOW, line_width: Math.max(3, s(5)) })
    canvas.drawLine({ x1: s(15), y1: s(10), x2: s(15), y2: s(44), color: YELLOW })
    canvas.drawRect({ x1: s(17), y1: s(10), x2: s(41), y2: s(26), color: 0x00ff88 })
    return
  }
  if (maneuver === 'turn-left') {
    canvas.drawLine({ x1: s(35), y1: s(42), x2: s(35), y2: s(22), color: COLOR })
    canvas.drawLine({ x1: s(35), y1: s(22), x2: s(11), y2: s(22), color: COLOR })
    canvas.drawLine({ x1: s(11), y1: s(22), x2: s(20), y2: s(13), color: COLOR })
    canvas.drawLine({ x1: s(11), y1: s(22), x2: s(20), y2: s(31), color: COLOR })
    return
  }
  if (maneuver === 'turn-right') {
    canvas.drawLine({ x1: s(17), y1: s(42), x2: s(17), y2: s(22), color: COLOR })
    canvas.drawLine({ x1: s(17), y1: s(22), x2: s(41), y2: s(22), color: COLOR })
    canvas.drawLine({ x1: s(41), y1: s(22), x2: s(32), y2: s(13), color: COLOR })
    canvas.drawLine({ x1: s(41), y1: s(22), x2: s(32), y2: s(31), color: COLOR })
    return
  }
  if (maneuver === 'slight-left') {
    canvas.drawLine({ x1: s(34), y1: s(42), x2: s(34), y2: s(28), color: COLOR })
    canvas.drawLine({ x1: s(34), y1: s(28), x2: s(15), y2: s(11), color: COLOR })
    canvas.drawLine({ x1: s(15), y1: s(11), x2: s(28), y2: s(11), color: COLOR })
    canvas.drawLine({ x1: s(15), y1: s(11), x2: s(15), y2: s(24), color: COLOR })
    return
  }
  if (maneuver === 'slight-right') {
    canvas.drawLine({ x1: s(18), y1: s(42), x2: s(18), y2: s(28), color: COLOR })
    canvas.drawLine({ x1: s(18), y1: s(28), x2: s(37), y2: s(11), color: COLOR })
    canvas.drawLine({ x1: s(37), y1: s(11), x2: s(24), y2: s(11), color: COLOR })
    canvas.drawLine({ x1: s(37), y1: s(11), x2: s(37), y2: s(24), color: COLOR })
    return
  }
  if (maneuver === 'sharp-left') {
    canvas.drawLine({ x1: s(35), y1: s(42), x2: s(35), y2: s(14), color: COLOR })
    canvas.drawLine({ x1: s(35), y1: s(14), x2: s(13), y2: s(35), color: COLOR })
    canvas.drawLine({ x1: s(13), y1: s(35), x2: s(13), y2: s(23), color: COLOR })
    canvas.drawLine({ x1: s(13), y1: s(35), x2: s(25), y2: s(35), color: COLOR })
    return
  }
  if (maneuver === 'sharp-right') {
    canvas.drawLine({ x1: s(17), y1: s(42), x2: s(17), y2: s(14), color: COLOR })
    canvas.drawLine({ x1: s(17), y1: s(14), x2: s(39), y2: s(35), color: COLOR })
    canvas.drawLine({ x1: s(39), y1: s(35), x2: s(39), y2: s(23), color: COLOR })
    canvas.drawLine({ x1: s(39), y1: s(35), x2: s(27), y2: s(35), color: COLOR })
    return
  }
  if (maneuver === 'uturn') {
    canvas.drawLine({ x1: s(37), y1: s(42), x2: s(37), y2: s(14), color: COLOR })
    canvas.drawLine({ x1: s(37), y1: s(14), x2: s(15), y2: s(14), color: COLOR })
    canvas.drawLine({ x1: s(15), y1: s(14), x2: s(15), y2: s(38), color: COLOR })
    canvas.drawLine({ x1: s(15), y1: s(38), x2: s(8), y2: s(30), color: COLOR })
    canvas.drawLine({ x1: s(15), y1: s(38), x2: s(22), y2: s(30), color: COLOR })
    return
  }
  if (maneuver === 'roundabout') {
    if (typeof canvas.strokeCircle === 'function') canvas.strokeCircle({ center_x: s(26), center_y: s(26), radius: s(11), color: COLOR })
    canvas.drawLine({ x1: s(26), y1: s(37), x2: s(26), y2: s(46), color: COLOR })
    canvas.drawLine({ x1: s(26), y1: s(15), x2: s(26), y2: s(6), color: COLOR })
    return
  }

  canvas.drawLine({ x1: s(26), y1: s(44), x2: s(26), y2: s(10), color: COLOR })
  canvas.drawLine({ x1: s(26), y1: s(10), x2: s(13), y2: s(23), color: COLOR })
  canvas.drawLine({ x1: s(26), y1: s(10), x2: s(39), y2: s(23), color: COLOR })
}

// Older firmware may lack individual Canvas methods or touch events.
function bindTap(control, callback) {
  try {
    control.addEventListener(event.CLICK_UP, callback)
  } catch (error) {
    console.log('Touch unavailable', String(error))
  }
}

function drawCompassNeedle(canvas, headingDeg, locked) {
  try {
    paintCompass(canvas, headingDeg, locked)
  } catch (error) {
    console.log('Compass unavailable', String(error))
  }
}

function paintCompass(canvas, headingDeg, locked) {
  if (!canvas) return
  const sz = s(44)
  const cx = Math.round(sz / 2)
  const cy = Math.round(sz / 2)
  canvas.clear({ x: 0, y: 0, w: sz, h: sz })
  canvas.drawCircle({ center_x: cx, center_y: cy, radius: s(20), color: 0x0b121c })
  const ringColor = locked ? 0xffd60a : 0x486581
  canvas.setPaint({ color: ringColor, line_width: locked ? 3 : 2 })
  if (typeof canvas.strokeCircle === 'function') canvas.strokeCircle({ center_x: cx, center_y: cy, radius: s(19), color: ringColor })

  // When locked North-Up, needle always points straight up (0°); otherwise points to -headingDeg
  const effDeg = locked ? 0 : -headingDeg
  const rad = ((effDeg - 90) * Math.PI) / 180
  const r = s(13)
  const nx = Math.round(cx + Math.cos(rad) * r)
  const ny = Math.round(cy + Math.sin(rad) * r)
  const sx = Math.round(cx - Math.cos(rad) * r)
  const sy = Math.round(cy - Math.sin(rad) * r)

  canvas.setPaint({ color: 0xff3b30, line_width: Math.max(3, s(4)) })
  canvas.drawLine({ x1: cx, y1: cy, x2: nx, y2: ny, color: 0xff3b30 })
  canvas.setPaint({ color: 0x9fb3c8, line_width: Math.max(2, s(3)) })
  canvas.drawLine({ x1: cx, y1: cy, x2: sx, y2: sy, color: 0x9fb3c8 })
  canvas.drawCircle({ center_x: cx, center_y: cy, radius: s(3), color: locked ? 0xffd60a : 0xffffff })
}

function drawElevationGraph(canvas, bins, w, h) {
  if (!canvas) return
  canvas.clear({ x: 0, y: 0, w: w, h: h })
  if (!bins || bins.length < 4) return

  const count = Math.floor(bins.length / 2)
  const padX = s(12)
  const usableW = Math.max(20, w - padX * 2)
  const colW = Math.max(2, Math.floor(usableW / count))
  const maxBarH = Math.max(s(8), Math.round(h * 0.36))

  for (let i = 0; i < count; i++) {
    const hPct = Math.max(12, Math.min(100, bins[i * 2] || 15))
    const grade = bins[i * 2 + 1] || 1
    const barH = Math.max(3, Math.round((hPct / 100) * maxBarH))
    const x1 = padX + i * colW
    const y1 = h - barH
    canvas.drawRect({
      x1: x1,
      y1: y1,
      x2: x1 + colW,
      y2: h,
      color: gradeColorHex(grade)
    })
  }

  // White current-position pin on the left edge of the profile
  const firstPct = Math.max(12, Math.min(100, bins[0] || 20))
  const pinTopY = Math.max(h - maxBarH - s(4), h - Math.round((firstPct / 100) * maxBarH) - s(6))
  canvas.setPaint({ color: 0xffffff, line_width: Math.max(2, s(2)) })
  canvas.drawLine({ x1: padX + s(2), y1: pinTopY, x2: padX + s(2), y2: h, color: 0xffffff })
  canvas.drawCircle({ center_x: padX + s(2), center_y: pinTopY, radius: s(4), color: 0xffffff })
}

Page(
  BasePage({
    state: {
      pollTimer: null,
      polling: false,
      refreshPending: false,
      mapEpoch: 0,
      compact: false,
      foreground: true,
      alwaysOn: false,
      renewAt: 0,
      destroyed: false,
      vibrator: null,
      hrSensor: null,
      heartRate: 0,
      showPaceInsteadOfHr: false,
      preferRoadFooter: false,
      lastAlertKey: '',
      lastManeuver: '',
      lastSpeedSignKey: '',
      lastHeadingBucket: -999,
      northUpLocked: false,
      pendingNorthUp: -1,
      lastElevKey: '',
      alertTimer: null,
      alertUntil: 0,
      phoneZoomId: 0,
      lastWakeActionMs: Date.now(),
      isScreenSleeping: false,
      mapSeq: 0,
      zoom: 16,
      keysBound: false,
      crownBound: false,
      crownDegrees: 0,
      lastCrownMs: 0,
      hasRealMap: false,
      mapImgPath: '',
      widgets: {}
    },

    onInit() {
      this.state.destroyed = false
      this.state.lastWakeActionMs = Date.now()
      this.keepScreenAwake(20000)
      try {
        setWakeUpRelaunch({ relaunch: true })
      } catch (e) {}
      try {
        this.state.vibrator = new Vibrator()
      } catch (e) {}
      try {
        const hr = new HeartRate()
        this.state.hrSensor = hr
        const cur = hr.getCurrent()
        if (cur && cur > 0) this.state.heartRate = cur
        this.state.hrCallback = () => {
          try {
            const val = hr.getCurrent()
            if (val && val > 0) {
              this.state.heartRate = val
            }
          } catch (e) {}
        }
        hr.onCurrentChange(this.state.hrCallback)
      } catch (e) {}
    },

    keepScreenAwake(ms) {
      const dur = ms || 60000
      try {
        setPageBrightTime({ brightTime: dur })
        pauseDropWristScreenOff({ duration: dur })
      } catch (e) {}
    },

    allowScreenOff() {
      try {
        resetPageBrightTime()
        resetDropWristScreenOff()
      } catch (e) {}
    },

    setSleepCurtain(sleeping) {
      if (this.state.isScreenSleeping === sleeping) return
      this.state.isScreenSleeping = sleeping
      const w = this.state.widgets
      if (w.sleepOverlay) {
        w.sleepOverlay.setProperty(prop.VISIBLE, sleeping)
      }
      if (w.sleepText) {
        w.sleepText.setProperty(prop.VISIBLE, sleeping)
      }
      if (sleeping) {
        this.allowScreenOff()
      } else {
        this.state.lastWakeActionMs = Date.now()
        this.keepScreenAwake(18000)
      }
    },

    build() {
      const midY = Math.round(SCREEN_H / 2)
      const signSz = s(52)
      const zoomSz = s(44)

      // 1. Base background
      createWidget(widget.FILL_RECT, {
        x: 0,
        y: 0,
        w: SCREEN_W,
        h: SCREEN_H,
        color: 0x05080d
      })

      // 2. FULL-SCREEN map image (bottom Z-layer — edge-to-edge Opsi B)
      this.state.widgets.mapImg = createWidget(widget.IMG, {
        x: 0,
        y: 0,
        w: SCREEN_W,
        h: SCREEN_H,
        auto_scale: true,
        src: 'map_bg.png'
      })

      // 3. Fallback vector canvas (DELETED once real map loads)
      this.state.widgets.canvas = createWidget(widget.CANVAS, {
        x: 0,
        y: 0,
        w: SCREEN_W,
        h: SCREEN_H
      })

      // 4. TOP FLOATING TRANSLUCENT GLASS PILL (Next turn + distance + orange progress bar)
      const topPillW = IS_SQUARE ? SCREEN_W - s(24) : s(252)
      const topPillH = s(88)
      const topPillX = Math.round((SCREEN_W - topPillW) / 2)
      const topPillY = IS_SQUARE ? s(10) : s(26)
      const topRadius = IS_SQUARE ? s(20) : s(30)

      createWidget(widget.FILL_RECT, {
        x: topPillX,
        y: topPillY,
        w: topPillW,
        h: topPillH,
        radius: topRadius,
        color: 0x0a1322,
        alpha: 175
      })
      this.state.widgets.topDivider = createWidget(widget.STROKE_RECT, {
        x: topPillX,
        y: topPillY,
        w: topPillW,
        h: topPillH,
        radius: topRadius,
        line_width: 2,
        color: 0x38506e
      })

      const arrowX = topPillX + s(16)
      const textX = topPillX + s(70)
      const textW = topPillW - s(82)

      this.state.widgets.arrowCanvas = createWidget(widget.CANVAS, {
        x: arrowX,
        y: topPillY + s(12),
        w: s(50),
        h: s(50)
      })
      drawManeuverIcon(this.state.widgets.arrowCanvas, 'idle', false)

      this.state.widgets.distTurn = createWidget(widget.TEXT, {
        x: textX,
        y: topPillY + s(8),
        w: textW,
        h: s(38),
        color: 0xffffff,
        text_size: s(32),
        align_h: align.LEFT,
        align_v: align.CENTER_V,
        text: tr('Menghubungkan', '连接中')
      })

      this.state.widgets.street = createWidget(widget.TEXT, {
        x: textX,
        y: topPillY + s(44),
        w: textW,
        h: s(24),
        color: 0xcbd5e1,
        text_size: s(18),
        align_h: align.LEFT,
        align_v: align.CENTER_V,
        text: tr('Menunggu Zepp', '正在连接 Zepp')
      })

      // Orange-gold turn progress bar tucked neatly inside bottom of top glass pill
      const barW = topPillW - s(56)
      const barX = topPillX + s(28)
      const barY = topPillY + topPillH - s(13)
      this.state.widgets.turnBarBg = createWidget(widget.FILL_RECT, {
        x: barX,
        y: barY,
        w: barW,
        h: s(6),
        radius: s(3),
        color: 0x243b53
      })
      this.state.widgets.turnBarFill = createWidget(widget.FILL_RECT, {
        x: barX,
        y: barY,
        w: s(12),
        h: s(6),
        radius: s(3),
        color: 0xff9100
      })
      this.state.turnBarMaxW = barW

      // Start polling independently of the optional HUD and fallback canvas.
      this.scheduleNextPoll(300)
      this.bindZoomInputs()
      try {
        this.buildHud(midY, signSz, zoomSz)
      } catch (error) {
        this.state.compact = true
        console.log('Compact layout', String(error))
      }
    },

    changeZoom(step) {
      if (this.state.destroyed) return
      this.state.lastWakeActionMs = Date.now()
      this.setSleepCurtain(false)
      const next = Math.max(14, Math.min(18, this.state.zoom + step))
      if (next === this.state.zoom) return
      this.state.zoom = next
      this.vibrateShort()
      this.scheduleNextPoll(100)
      const status = this.state.widgets.status
      if (status) status.setProperty(prop.TEXT, tr('Zoom ', '缩放 ') + next + 'x')
    },

    bindZoomInputs() {
      const state = this.state
      if (state.destroyed) return
      if (!state.keysBound) {
        try {
          onKey({
            callback: (key, action) => {
              if (!state.keysBound || state.destroyed || action !== KEY_EVENT_CLICK) return false
              if (key === KEY_HOME || key === KEY_UP) this.changeZoom(1)
              else if (key === KEY_SHORTCUT || key === KEY_DOWN) this.changeZoom(-1)
              else return false
              return true
            }
          })
          state.keysBound = true
        } catch (err) {
          console.log('Keys unavailable', String(err))
        }
      }
      if (!state.crownBound) {
        try {
          onDigitalCrown({
            callback: (key, degree) => {
              if (!state.crownBound || state.destroyed || key !== KEY_HOME || !degree) return
              const now = Date.now()
              if (now - state.lastCrownMs > 350 || state.crownDegrees * degree < 0) {
                state.crownDegrees = 0
              }
              state.lastCrownMs = now
              state.crownDegrees += degree
              // Zepp reports clockwise motion as negative degrees.
              if (Math.abs(state.crownDegrees) >= 15) {
                this.changeZoom(state.crownDegrees < 0 ? 1 : -1)
                state.crownDegrees %= 15
              }
            }
          })
          state.crownBound = true
        } catch (err) {
          console.log('Crown unavailable', String(err))
        }
      }
    },

    unbindZoomInputs() {
      const state = this.state
      if (state.keysBound) {
        state.keysBound = false
        try { offKey() } catch (err) {}
      }
      if (state.crownBound) {
        state.crownBound = false
        try { offDigitalCrown() } catch (err) {}
      }
      state.crownDegrees = 0
    },

    onShow() {
      this.state.foreground = true
      this.bindZoomInputs()
    },

    onHide() {
      this.state.foreground = false
      this.state.alwaysOn = false
      this.allowScreenOff()
      this.cancelNavVibration()
      this.unbindZoomInputs()
    },

    buildHud(midY, signSz, zoomSz) {
      // 4b. MID-LEFT FLOATING GLASS PILL: HR/Pace (Trail HUD) OR Speed Limit Sign (Road)
      const leftX = IS_SQUARE ? s(10) : s(16)
      const hrPillW = s(104)
      const hrPillH = s(42)
      const hrPillY = midY - Math.round(hrPillH / 2)

      this.state.widgets.hrPillBg = createWidget(widget.FILL_RECT, {
        x: leftX,
        y: hrPillY,
        w: hrPillW,
        h: hrPillH,
        radius: Math.round(hrPillH / 2),
        color: 0x0a1322,
        alpha: 175
      })
      this.state.widgets.hrPillBorder = createWidget(widget.STROKE_RECT, {
        x: leftX,
        y: hrPillY,
        w: hrPillW,
        h: hrPillH,
        radius: Math.round(hrPillH / 2),
        line_width: 2,
        color: 0x38506e
      })
      this.state.widgets.hrPillBg.setProperty(prop.VISIBLE, false)
      this.state.widgets.hrPillBorder.setProperty(prop.VISIBLE, false)

      this.state.widgets.hrPaceText = createWidget(widget.TEXT, {
        x: leftX,
        y: hrPillY,
        w: hrPillW,
        h: hrPillH,
        color: 0xff5252,
        text_size: s(21),
        align_h: align.CENTER_H,
        align_v: align.CENTER_V,
        text: ''
      })
      bindTap(this.state.widgets.hrPaceText, () => {
        this.state.showPaceInsteadOfHr = !this.state.showPaceInsteadOfHr
        this.state.lastWakeActionMs = Date.now()
      })

      // Compact Waypoint Glass Pill (shown only when hiking/touring next waypoint exists)
      const wpPillY = hrPillY + hrPillH + s(8)
      const wpPillW = s(126)
      const wpPillH = s(68)
      this.state.widgets.wpPillBg = createWidget(widget.FILL_RECT, {
        x: leftX,
        y: wpPillY,
        w: wpPillW,
        h: wpPillH,
        radius: s(16),
        color: 0x0a1322,
        alpha: 175
      })
      this.state.widgets.wpPillBg.setProperty(prop.VISIBLE, false)

      this.state.widgets.wpName = createWidget(widget.TEXT, {
        x: leftX + s(8),
        y: wpPillY + s(4),
        w: wpPillW - s(16),
        h: s(22),
        color: 0xffffff,
        text_size: s(18),
        align_h: align.LEFT,
        align_v: align.CENTER_V,
        text: ''
      })
      this.state.widgets.wpDist = createWidget(widget.TEXT, {
        x: leftX + s(8),
        y: wpPillY + s(25),
        w: wpPillW - s(16),
        h: s(20),
        color: 0xe2e8f0,
        text_size: s(17),
        align_h: align.LEFT,
        align_v: align.CENTER_V,
        text: ''
      })
      this.state.widgets.wpClimb = createWidget(widget.TEXT, {
        x: leftX + s(8),
        y: wpPillY + s(44),
        w: wpPillW - s(16),
        h: s(20),
        color: 0x00ff88,
        text_size: s(17),
        align_h: align.LEFT,
        align_v: align.CENTER_V,
        text: ''
      })

      // Speed limit sign (shown during road driving)
      const signY = midY - Math.round(signSz / 2)
      this.state.widgets.speedSignCanvas = createWidget(widget.CANVAS, {
        x: leftX,
        y: signY,
        w: signSz,
        h: signSz
      })
      this.state.widgets.speedSignText = createWidget(widget.TEXT, {
        x: leftX,
        y: signY,
        w: signSz,
        h: signSz,
        color: 0x0b0f14,
        text_size: s(21),
        align_h: align.CENTER_H,
        align_v: align.CENTER_V,
        text: ''
      })

      // 5. RIGHT SIDE: Mini Compass (top-right safe zone) + Translucent Zoom +/- (mid-right)
      this.state.widgets.compassCanvas = createWidget(widget.CANVAS, {
        x: SCREEN_W - (IS_SQUARE ? s(56) : s(110)),
        y: IS_SQUARE ? s(106) : s(114),
        w: s(44),
        h: s(44)
      })
      drawCompassNeedle(this.state.widgets.compassCanvas, 0, false)
      bindTap(this.state.widgets.compassCanvas, () => {
        this.state.lastWakeActionMs = Date.now()
        this.state.northUpLocked = !this.state.northUpLocked
        this.state.pendingNorthUp = this.state.northUpLocked ? 1 : 0
        this.state.lastHeadingBucket = -999
        drawCompassNeedle(this.state.widgets.compassCanvas, 0, this.state.northUpLocked)
        this.vibrateShort()
        if (this.state.widgets.status) {
          this.state.widgets.status.setProperty(
            prop.TEXT,
            this.state.northUpLocked ? tr('Kunci Utara', '北向上') : tr('Kompas Aktif', '朝向向上')
          )
        }
        this.scheduleNextPoll(100)
      })

      // Compact Zoom + / - buttons at mid-right safe zone
      const zoomX = SCREEN_W - (IS_SQUARE ? s(12) : s(18)) - zoomSz
      createWidget(widget.BUTTON, {
        x: zoomX,
        y: midY - zoomSz - s(4),
        w: zoomSz,
        h: zoomSz,
        radius: Math.round(zoomSz / 2),
        normal_color: 0x0a1322,
        press_color: 0x00a8ff,
        color: 0xffffff,
        text_size: s(24),
        text: '+',
        click_func: () => this.changeZoom(1)
      })

      createWidget(widget.BUTTON, {
        x: zoomX,
        y: midY + s(4),
        w: zoomSz,
        h: zoomSz,
        radius: Math.round(zoomSz / 2),
        normal_color: 0x0a1322,
        press_color: 0x00a8ff,
        color: 0xffffff,
        text_size: s(24),
        text: '-',
        click_func: () => this.changeZoom(-1)
      })

      // 6. BOTTOM FLOATING TRANSLUCENT GLASS PILL (Unified Telemetry + Optional Elevation Graph)
      const botPillW = IS_SQUARE ? SCREEN_W - s(24) : s(262)
      const botPillH = s(68)
      const botPillX = Math.round((SCREEN_W - botPillW) / 2)
      const botPillY = SCREEN_H - botPillH - (IS_SQUARE ? s(10) : s(26))
      const botRadius = IS_SQUARE ? s(20) : s(28)

      createWidget(widget.FILL_RECT, {
        x: botPillX,
        y: botPillY,
        w: botPillW,
        h: botPillH,
        radius: botRadius,
        color: 0x0a1322,
        alpha: 175
      })
      this.state.widgets.bottomDivider = createWidget(widget.STROKE_RECT, {
        x: botPillX,
        y: botPillY,
        w: botPillW,
        h: botPillH,
        radius: botRadius,
        line_width: 2,
        color: 0x38506e
      })

      const elevPad = s(18)
      const elevW = botPillW - elevPad * 2
      const elevH = botPillH - s(12)
      this.state.elevW = elevW
      this.state.elevH = elevH
      this.state.widgets.elevCanvas = createWidget(widget.CANVAS, {
        x: botPillX + elevPad,
        y: botPillY + s(6),
        w: elevW,
        h: elevH
      })

      // 3 crisp telemetry columns inside bottom pill (shared cleanly between Road & Trail/Elev!)
      const colPad = s(14)
      const colW = Math.floor((botPillW - colPad * 2) / 3)
      const rowY = botPillY + s(8)

      this.state.widgets.eta = createWidget(widget.TEXT, {
        x: botPillX + colPad,
        y: rowY,
        w: colW,
        h: s(30),
        color: 0x00ff88,
        text_size: s(20),
        align_h: align.CENTER_H,
        align_v: align.CENTER_V,
        text: '--'
      })

      this.state.widgets.totalDist = createWidget(widget.TEXT, {
        x: botPillX + colPad + colW,
        y: rowY,
        w: colW,
        h: s(30),
        color: 0xffffff,
        text_size: s(20),
        align_h: align.CENTER_H,
        align_v: align.CENTER_V,
        text: '--'
      })

      this.state.widgets.speed = createWidget(widget.TEXT, {
        x: botPillX + colPad + colW * 2,
        y: rowY,
        w: colW,
        h: s(30),
        color: 0xff9100,
        text_size: s(20),
        align_h: align.CENTER_H,
        align_v: align.CENTER_V,
        text: tr('0 km/j', '0 km/h')
      })

      this.state.widgets.status = createWidget(widget.TEXT, {
        x: botPillX + s(16),
        y: botPillY + s(40),
        w: botPillW - s(32),
        h: s(22),
        color: 0x9fb3c8,
        text_size: s(15),
        align_h: align.CENTER_H,
        align_v: align.CENTER_V,
        text: tr('Menghubungkan...', '正在连接…')
      })

      // Tap bottom pill to toggle Elevation Graph vs Road Telemetry
      const toggleFooterMode = () => {
        this.state.preferRoadFooter = !this.state.preferRoadFooter
        this.state.lastElevKey = ''
        this.state.lastWakeActionMs = Date.now()
      }
      bindTap(this.state.widgets.status, toggleFooterMode)
      bindTap(this.state.widgets.totalDist, toggleFooterMode)

      // 7. AMOLED AUTO SCREEN-OFF BATTERY SAVER CURTAIN (pure black, wakes on turn or tap)
      this.state.widgets.sleepOverlay = createWidget(widget.FILL_RECT, {
        x: 0,
        y: 0,
        w: SCREEN_W,
        h: SCREEN_H,
        color: 0x000000
      })
      this.state.widgets.sleepOverlay.setProperty(prop.VISIBLE, false)
      bindTap(this.state.widgets.sleepOverlay, () => {
        this.setSleepCurtain(false)
      })

      this.state.widgets.sleepText = createWidget(widget.TEXT, {
        x: s(40),
        y: Math.round(SCREEN_H / 2) - s(30),
        w: SCREEN_W - s(80),
        h: s(60),
        color: 0x334e68,
        text_size: s(20),
        align_h: align.CENTER_H,
        align_v: align.CENTER_V,
        text: tr('Hemat Baterai\nKetuk / Tunggu Belokan', '省电模式\n轻触或等待转弯')
      })
      this.state.widgets.sleepText.setProperty(prop.VISIBLE, false)
      bindTap(this.state.widgets.sleepText, () => {
        this.setSleepCurtain(false)
      })

      this.drawMiniMap([])
    },

    onReceivedFile(file) {
      if (!file) return
      file.on('change', (event) => {
        if (this.state.destroyed) return
        const readyState = event && event.data ? event.data.readyState : ''
        if (readyState === 'transferred' && file.filePath) {
          const params = file.params || {}
          if (params.type === 'map') {
            const seq = Number(params.seq)
            const epoch = Number(params.epoch || 0)
            if (!(seq > 0) || epoch < this.state.mapEpoch ||
                (epoch === this.state.mapEpoch && seq <= this.state.mapSeq)) return
            if (!this.state.widgets.mapImg) return
            this.showMapImage(file.filePath)
            this.state.mapEpoch = epoch
            this.state.mapSeq = seq
          }
        }
      })
    },

    showMapImage(filePath) {
      const prevPath = this.state.mapImgPath
      if (this.state.widgets.canvas) {
        try {
          this.state.widgets.canvas.clear({ x: 0, y: 0, w: SCREEN_W, h: SCREEN_H })
          deleteWidget(this.state.widgets.canvas)
        } catch (e) {}
        this.state.widgets.canvas = null
      }

      if (this.state.widgets.mapImg) {
        this.state.widgets.mapImg.setProperty(prop.MORE, {
          x: 0,
          y: 0,
          w: SCREEN_W,
          h: SCREEN_H,
          auto_scale: true,
          src: filePath
        })
      }

      this.state.mapImgPath = filePath
      this.state.hasRealMap = true
      if (prevPath && prevPath !== filePath) {
        try {
          rmSync({ path: prevPath })
        } catch (e) {}
      }
    },

    scheduleNextPoll(delayMs) {
      if (this.state.destroyed) return
      if (this.state.polling) {
        this.state.refreshPending = true
        return
      }
      if (this.state.pollTimer !== null) {
        clearTimeout(this.state.pollTimer)
      }
      this.state.pollTimer = setTimeout(() => {
        this.state.pollTimer = null
        this.fetchNav()
      }, delayMs)
    },

    finishPoll(delayMs) {
      this.state.polling = false
      this.scheduleNextPoll(this.state.refreshPending ? 40 : delayMs)
      this.state.refreshPending = false
    },

    fetchNav() {
      if (this.state.destroyed || this.state.polling) return
      this.state.polling = true
      const started = Date.now()
      const reqPayload = {
        method: 'GET_NAV',
        mapSeq: this.state.mapSeq,
        mapEpoch: this.state.mapEpoch,
        phoneZoomId: this.state.phoneZoomId,
        zoom: this.state.zoom
      }
      if (this.state.pendingNorthUp === 0 || this.state.pendingNorthUp === 1) {
        reqPayload.northUp = this.state.pendingNorthUp
        this.state.pendingNorthUp = -1
      }
      let request
      try {
        request = this.request(reqPayload, { timeout: 5000 })
        if (!request || typeof request.then !== 'function') throw Error('Zepp')
      } catch (error) {
        this.finishPoll(1500)
        this.showConnectionError(tr('Zepp belum siap', '等待 Zepp 服务'))
        return
      }
      request
        .then((res) => {
          if (this.state.destroyed) return
          if (res && res.ok && res.data) {
            this.updateScreenPolicy(res.data)
            this.applyWatchControls(res.data)
            try {
              if (this.state.compact) this.updateCompact(res.data)
              else this.updateUI(res.data)
            } catch (error) {
              this.state.compact = true
              this.updateCompact(res.data)
            }
          } else {
            const msg = res && res.error ? res.error : tr('Server HP mati', '手机服务未启动')
            this.showConnectionError(msg === 'EMPTY_PHONE_RESPONSE' ? tr('Respons HP kosong', '手机响应为空') : String(msg).replace('PHONE_ERROR: ', tr('HP: ', '手机：')))
          }
          // Budget the round trip into the interval. Leave BLE time for map files.
          const active = res && res.ok && res.data && res.data.active
          const elapsed = Math.max(0, Date.now() - started)
          this.finishPoll(this.state.isScreenSleeping ? 2000 :
            active ? Math.max(120, 650 - elapsed) : 1000)
        })
        .catch((err) => {
          if (this.state.destroyed) return
          const errStr =
            err && err.message
              ? err.message
              : typeof err === 'string'
                ? err
                : tr('BLE timeout', '蓝牙超时')
          this.finishPoll(1500)
          this.showConnectionError(tr('Err: ', '错误：') + String(errStr).slice(0, 24))
        })
    },

    showConnectionError(message) {
      const w = this.state.widgets
      w.distTurn.setProperty(prop.TEXT, tr('Menghubungkan', '连接中'))
      w.street.setProperty(prop.TEXT, message)
    },

    updateRoadFooter(nav) {
      const w = this.state.widgets
      const speed = Math.round(nav.speedKmh || 0) + tr(' km/j', ' km/h')
      const duration = formatEta(nav.etaSeconds)
      const detail = nav.active
        ? vehicleName(nav.vehicle || 'Nav') + ' • ' + duration + (nav.autoScreenOff === true ? ' • 🔋' : '')
        : tr('Terhubung', '已连接')
      // Compact mode may have only part of the HUD. Keep each readout independent.
      const write = (control, text, color) => {
        if (!control) return
        try {
          control.setProperty(prop.TEXT, text)
          control.setProperty(prop.VISIBLE, true)
          if (color !== undefined) control.setProperty(prop.COLOR, color)
        } catch (error) {
          console.log('Footer unavailable', String(error))
        }
      }
      write(w.eta, nav.active ? formatDistance(nav.totalDistance) : '--', 0x00ff88)
      write(w.totalDist, nav.active ? (nav.arrivalTime || duration) : '--', 0xffffff)
      write(w.speed, speed, nav.overspeed ? 0xff3b30 : 0x00e5ff)
      write(w.status, detail)
      try {
        if (w.elevCanvas) w.elevCanvas.setProperty(prop.VISIBLE, false)
      } catch (error) {}
    },

    updateCompact(nav) {
      const w = this.state.widgets
      const maneuver = nav.active ? (nav.maneuver || 'straight') : 'idle'
      w.distTurn.setProperty(prop.TEXT, nav.offRoute ? tr('Keluar Jalur', '偏离路线') :
        nav.active ? formatDistance(nav.distanceToTurn) : tr('Terhubung', '已连接'))
      w.street.setProperty(prop.TEXT, !nav.active ? tr('Pilih tujuan / GPX di HP', '请在手机选择目的地或 GPX') :
        nav.offRoute ? formatDistance(nav.offRouteDist) :
        nav.nextStreet === 'Heading back' ? tr('Kembali ke Start', '返回起点') :
        (nav.nextStreet || nav.streetName || tr('Ikuti rute', '沿路线行进')))
      this.updateRoadFooter(nav)
      try {
        drawManeuverIcon(w.arrowCanvas, maneuver, Boolean(nav.trailMode))
      } catch (error) {
        console.log('Arrow unavailable', String(error))
      }
    },

    updateUI(nav) {
      const w = this.state.widgets
      const serverNorthUp = Boolean(nav.northUp)
      if (this.state.pendingNorthUp === -1) {
        this.state.northUpLocked = serverNorthUp
      }
      this.updateSpeedLimitUI(nav)

      // Rotate mini compass when heading or lock state changes
      const hdg = typeof nav.heading === 'number' ? nav.heading : 0
      const hdgBucket = Math.round(hdg / 5) * 2 + (this.state.northUpLocked ? 1 : 0)
      if (this.state.lastHeadingBucket !== hdgBucket) {
        this.state.lastHeadingBucket = hdgBucket
        drawCompassNeedle(w.compassCanvas, hdg, this.state.northUpLocked)
      }

      if (!nav.active) {
        this.setSleepCurtain(false)
        if (this.state.lastManeuver !== 'idle') {
          this.state.lastManeuver = 'idle'
          drawManeuverIcon(w.arrowCanvas, 'idle', false)
        }
        w.distTurn.setProperty(prop.COLOR, 0xffffff)
        w.distTurn.setProperty(prop.TEXT, tr('Siap', '就绪'))
        if (w.topDivider) w.topDivider.setProperty(prop.COLOR, 0x38506e)
        if (w.bottomDivider) w.bottomDivider.setProperty(prop.COLOR, 0x38506e)
        w.street.setProperty(prop.TEXT, tr('Pilih tujuan / GPX di HP', '请在手机选择目的地或 GPX'))
        w.turnBarFill.setProperty(prop.W, s(8))
        w.hrPillBg.setProperty(prop.VISIBLE, false)
        w.hrPillBorder.setProperty(prop.VISIBLE, false)
        w.hrPaceText.setProperty(prop.TEXT, '')
        w.wpPillBg.setProperty(prop.VISIBLE, false)
        w.wpName.setProperty(prop.TEXT, '')
        w.wpDist.setProperty(prop.TEXT, '')
        w.wpClimb.setProperty(prop.TEXT, '')
        w.elevCanvas.setProperty(prop.VISIBLE, false)
        w.elevCanvas.clear({ x: 0, y: 0, w: this.state.elevW, h: this.state.elevH })
        w.eta.setProperty(prop.VISIBLE, true)
        w.totalDist.setProperty(prop.VISIBLE, true)
        w.speed.setProperty(prop.VISIBLE, true)
        w.status.setProperty(prop.VISIBLE, true)
        w.eta.setProperty(prop.TEXT, '--')
        w.totalDist.setProperty(prop.TEXT, '--')
        w.speed.setProperty(prop.COLOR, 0x00e5ff)
        w.speed.setProperty(prop.TEXT, (nav.speedKmh || 0) + tr(' km/j', ' km/h'))
        w.status.setProperty(prop.TEXT, vehicleName(nav.vehicle || 'Motor') + tr(' • Terhubung', ' • 已连接'))
        if (!this.state.hasRealMap) {
          this.drawMiniMap([])
        }
        return
      }

      const isTrail = Boolean(nav.trailMode)
      const isHeadingBack = Boolean(nav.headingBack)
      const isOffRoute = Boolean(nav.offRoute)
      const isBike = nav.vehicle === 'Sepeda'
      const maneuver = nav.maneuver || 'straight'
      const manKey = maneuver + (isTrail ? '_t' : '_r')
      if (this.state.lastManeuver !== manKey) {
        this.state.lastManeuver = manKey
        drawManeuverIcon(w.arrowCanvas, maneuver, isTrail)
      }

      const isHeadingBackBanner = isHeadingBack && nav.nextStreet === 'Heading back'
      if (isOffRoute) {
        w.distTurn.setProperty(prop.TEXT, tr('Keluar Jalur', '偏离路线'))
        w.distTurn.setProperty(prop.COLOR, 0xff3b30)
        w.street.setProperty(prop.TEXT, tr('Kembali ', '请返回 ') + (nav.offRouteDist || 0) + ' m')
        if (w.topDivider) w.topDivider.setProperty(prop.COLOR, 0xff3b30)
      } else {
        w.distTurn.setProperty(prop.COLOR, 0xffffff)
        if (w.topDivider && !nav.overspeed) w.topDivider.setProperty(prop.COLOR, 0x38506e)
        w.distTurn.setProperty(
          prop.TEXT,
          isHeadingBackBanner ? tr('Balik Start', '返航') : formatDistance(nav.distanceToTurn)
        )
        w.street.setProperty(
          prop.TEXT,
          isHeadingBackBanner ? tr('Kembali ke Start', '返回起点') : (nav.nextStreet || nav.streetName || tr('Ikuti rute', '沿路线行进'))
        )
      }

      // Orange turn progress bar
      const pct = Math.max(5, Math.min(100, nav.turnProgress || 20))
      w.turnBarFill.setProperty(prop.W, Math.max(s(10), Math.round((this.state.turnBarMaxW * pct) / 100)))

      // Mid-Left Floating Glass Pill: HR/Pace (Trail/Bike) + Optional Next Waypoint Pill
      if (isTrail) {
        const altMetric = isBike ? (Math.round(nav.speedKmh || 0) + tr(' km/j', ' km/h')) : (nav.paceText || '--:--')
        const showHr = !this.state.showPaceInsteadOfHr && this.state.heartRate > 0
        const hrLabel = showHr ? ('♥ ' + this.state.heartRate) : altMetric
        w.hrPillBg.setProperty(prop.VISIBLE, true)
        w.hrPillBorder.setProperty(prop.VISIBLE, true)
        w.hrPaceText.setProperty(prop.TEXT, hrLabel)
        w.hrPaceText.setProperty(prop.COLOR, showHr ? 0xff5252 : 0x00e5ff)

        const wpName = nav.nextWpName || ''
        if (wpName) {
          w.wpPillBg.setProperty(prop.VISIBLE, true)
          w.wpName.setProperty(prop.TEXT, wpName.slice(0, 11))
          w.wpDist.setProperty(prop.TEXT, formatDistance(nav.nextWpDist))
          w.wpClimb.setProperty(prop.TEXT, nav.nextWpClimb > 0 ? '↑ ' + nav.nextWpClimb + ' m' : '')
        } else {
          w.wpPillBg.setProperty(prop.VISIBLE, false)
          w.wpName.setProperty(prop.TEXT, '')
          w.wpDist.setProperty(prop.TEXT, '')
          w.wpClimb.setProperty(prop.TEXT, '')
        }
      } else {
        w.hrPillBg.setProperty(prop.VISIBLE, false)
        w.hrPillBorder.setProperty(prop.VISIBLE, false)
        w.hrPaceText.setProperty(prop.TEXT, '')
        w.wpPillBg.setProperty(prop.VISIBLE, false)
        w.wpName.setProperty(prop.TEXT, '')
        w.wpDist.setProperty(prop.TEXT, '')
        w.wpClimb.setProperty(prop.TEXT, '')
      }

      // Bottom Floating Glass Pill: Unified Clean Telemetry + Subtle Elevation Graph behind text
      const hasElevGraph = Boolean(nav.hasElevation && nav.elevBins && nav.elevBins.length >= 4 && !this.state.preferRoadFooter)
      if (hasElevGraph) {
        const distStr = formatDistance(nav.totalDistance)
        const arrivalStr = nav.arrivalTime || formatEta(nav.etaSeconds)
        w.eta.setProperty(prop.VISIBLE, true)
        w.totalDist.setProperty(prop.VISIBLE, true)
        w.speed.setProperty(prop.VISIBLE, true)
        w.elevCanvas.setProperty(prop.VISIBLE, true)
        w.status.setProperty(prop.VISIBLE, false)
        const elevKey = nav.elevBins.join(',')
        if (this.state.lastElevKey !== elevKey) {
          this.state.lastElevKey = elevKey
          drawElevationGraph(w.elevCanvas, nav.elevBins, this.state.elevW, this.state.elevH)
        }
        const showDescent = isHeadingBack && (nav.descentAhead || 0) > (nav.climbAhead || 0)
        const elevTxt = showDescent ? '↓ ' + (nav.descentAhead || 0) + ' m' : '↑ ' + (nav.climbAhead || 0) + ' m'
        w.eta.setProperty(prop.COLOR, 0x00ff88)
        w.eta.setProperty(prop.TEXT, distStr)
        w.totalDist.setProperty(prop.COLOR, 0xffffff)
        w.totalDist.setProperty(prop.TEXT, arrivalStr)
        w.speed.setProperty(prop.COLOR, 0xff9100)
        w.speed.setProperty(prop.TEXT, elevTxt)
      } else {
        this.updateRoadFooter(nav)
      }

      if (!this.state.hasRealMap) {
        this.drawMiniMap(nav.routePoints || [])
      }
    },

    updateSpeedLimitUI(nav) {
      const w = this.state.widgets
      const limit = !nav.trailMode && typeof nav.speedLimit === 'number' ? nav.speedLimit : 0
      const overspeed = Boolean(nav.overspeed && limit > 0)
      const signKey = limit + '_' + (overspeed ? '1' : '0')
      const signSz = s(52)
      const half = Math.round(signSz / 2)

      if (this.state.lastSpeedSignKey !== signKey) {
        this.state.lastSpeedSignKey = signKey
        if (w.speedSignCanvas && w.speedSignText) {
          w.speedSignCanvas.clear({ x: 0, y: 0, w: signSz, h: signSz })
          if (limit > 0) {
            w.speedSignCanvas.drawCircle({
              center_x: half,
              center_y: half,
              radius: s(24),
              color: 0xe53935
            })
            w.speedSignCanvas.drawCircle({
              center_x: half,
              center_y: half,
              radius: s(18),
              color: overspeed ? 0xffebee : 0xffffff
            })
            w.speedSignText.setProperty(prop.MORE, {
              text: String(limit),
              color: overspeed ? 0xd50000 : 0x0b0f14
            })
          } else {
            w.speedSignText.setProperty(prop.TEXT, '')
          }
        }

        const speedColor = overspeed ? 0xff3b30 : 0x00e5ff
        const divColor = overspeed ? 0xff3b30 : 0x38506e
        if (w.speed) w.speed.setProperty(prop.COLOR, speedColor)
        if (w.topDivider) w.topDivider.setProperty(prop.COLOR, divColor)
        if (w.bottomDivider) w.bottomDivider.setProperty(prop.COLOR, divColor)
      }
    },

    drawMiniMap(points) {
      const canvas = this.state.widgets.canvas
      if (!canvas || this.state.hasRealMap) return

      const cx = Math.round(SCREEN_W / 2)
      const cy = Math.round(SCREEN_H * 0.56)
      const scale = (SCREEN_W / 480) * 1.4

      canvas.clear({ x: 0, y: 0, w: SCREEN_W, h: SCREEN_H })

      if (points && points.length >= 2) {
        canvas.setPaint({ color: 0x2196f3, line_width: Math.max(5, s(8)) })
        for (let i = 0; i < points.length - 1; i++) {
          const p1 = points[i]
          const p2 = points[i + 1]
          if (!p1 || !p2 || p1.length < 2 || p2.length < 2) continue
          canvas.drawLine({
            x1: Math.round(cx + p1[0] * scale),
            y1: Math.round(cy + p1[1] * scale),
            x2: Math.round(cx + p2[0] * scale),
            y2: Math.round(cy + p2[1] * scale),
            color: 0x2196f3
          })
        }
      }

      canvas.setPaint({ color: 0xffffff, line_width: 2 })
      canvas.drawCircle({
        center_x: cx,
        center_y: cy,
        radius: s(10),
        color: 0x00ff88
      })
      if (typeof canvas.strokeCircle === 'function') canvas.strokeCircle({
        center_x: cx,
        center_y: cy,
        radius: s(14),
        color: 0xffffff
      })
    },

    vibrateShort() {
      if (!this.state.vibrator) return
      try {
        this.state.vibrator.stop()
        this.state.vibrator.setMode(27)
        this.state.vibrator.start()
      } catch (e) {}
    },

    // Called before either renderer, including the compact fallback on Balance.
    updateScreenPolicy(nav) {
      const state = this.state
      if (!state.foreground || state.destroyed) return
      const now = Date.now()
      if (nav.active && nav.autoScreenOff !== true) {
        this.setSleepCurtain(false)
        if (!state.alwaysOn || now >= state.renewAt) {
          this.keepScreenAwake(60000)
          state.renewAt = now + 30000
        }
        state.alwaysOn = true
        return
      }
      if (state.alwaysOn) {
        state.alwaysOn = false
        this.allowScreenOff()
      }
      if (!nav.active || now < state.alertUntil || nav.wakeAlert) {
        this.setSleepCurtain(false)
      } else if (now - state.lastWakeActionMs > 12000) {
        this.setSleepCurtain(true)
      }
    },

    applyWatchControls(nav) {
      const state = this.state
      // Acknowledge only phone button presses. Normal polls never override a local zoom.
      if (nav.phoneZoomId && nav.phoneZoomId !== state.phoneZoomId &&
          nav.zoom >= 14 && nav.zoom <= 18) {
        state.phoneZoomId = nav.phoneZoomId
        state.zoom = nav.zoom
      }
      if (!state.foreground || !nav.active || nav.vibrationEnabled === false) {
        if (nav.active) state.lastAlertKey = nav.watchAlert || state.lastAlertKey
        else state.lastAlertKey = ''
        this.cancelNavVibration()
        return
      }
      const key = nav.watchAlert
      if (!key || key === state.lastAlertKey) return
      const kind = key.split(':')[0]
      if (kind !== 'turn' && kind !== 'off' && kind !== 'arrive') return
      state.lastAlertKey = key
      state.alertUntil = Date.now() + 10000
      this.setSleepCurtain(false)
      if (!state.alwaysOn) this.keepScreenAwake(10000)
      this.cancelNavVibration()
      if (!state.vibrator) return

      // Zepp provides fixed-strength long scenes. Vary their duration instead.
      const level = nav.vibrationStrength === 1 ? 0 : nav.vibrationStrength === 2 ? 1 : 2
      const longMs = [400, 650, 1000][level]
      const durations = kind === 'arrive' ? [longMs, 120, longMs] :
        kind === 'off' ? [longMs, longMs] : [longMs]
      const pulse = index => {
        if (state.destroyed || index >= durations.length) return
        try {
          const mode = durations[index] === longMs ? VIBRATOR_SCENE_DURATION_LONG :
            [VIBRATOR_SCENE_SHORT_LIGHT, VIBRATOR_SCENE_SHORT_MIDDLE, VIBRATOR_SCENE_SHORT_STRONG][level]
          state.vibrator.start({ mode })
          state.alertTimer = setTimeout(() => {
            state.alertTimer = null
            if (state.destroyed) return
            try { state.vibrator.stop() } catch (error) {}
            if (index + 1 < durations.length) {
              state.alertTimer = setTimeout(() => pulse(index + 1), 280)
            }
          }, durations[index])
        } catch (error) {
          state.alertTimer = null
        }
      }
      pulse(0)
    },

    cancelNavVibration() {
      if (this.state.alertTimer === null) return
      clearTimeout(this.state.alertTimer)
      this.state.alertTimer = null
      try { this.state.vibrator.stop() } catch (error) {}
    },

    onDestroy() {
      this.cancelNavVibration()
      this.state.destroyed = true
      this.unbindZoomInputs()
      if (this.state.pollTimer) {
        clearTimeout(this.state.pollTimer)
        this.state.pollTimer = null
      }
      if (this.state.mapImgPath) {
        try {
          rmSync({ path: this.state.mapImgPath })
        } catch (e) {}
        this.state.mapImgPath = ''
      }
      if (this.state.hrSensor && this.state.hrCallback) {
        try {
          this.state.hrSensor.offCurrentChange(this.state.hrCallback)
        } catch (e) {}
      }
      if (this.state.vibrator) {
        try {
          this.state.vibrator.stop()
        } catch (e) {}
      }
      try {
        resetPageBrightTime()
        resetDropWristScreenOff()
      } catch (e) {}
    }
  })
)
