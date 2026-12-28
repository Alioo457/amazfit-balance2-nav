import { common } from '@kit.AbilityKit';
import { display, window } from '@kit.ArkUI';
import { util } from '@kit.ArkTS';
import { fileUri } from '@kit.CoreFileKit';
import { vibrator } from '@kit.SensorServiceKit';
import { wearEngine } from '@kit.WearEngine';
import { i18n } from '@kit.LocalizationKit';
const language: string = i18n.System.getSystemLanguage();
const chinese: boolean = language === 'zh' || language.startsWith('zh-Hans') || language === 'zh-CN' || language === 'zh-SG';

function tr(original: string, zh: string): string {
  return chinese ? zh : original
}

function vehicleName(value: string): string {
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

// Package name & SHA-256 fingerprint of your Android Companion app (without colons).
// Replace PHONE_FINGERPRINT with the SHA-256 fingerprint registered in AppGallery Connect.
const PHONE_PKG_NAME: string = 'id.amazfit.navcompanion';
const PHONE_FINGERPRINT: string = '7E85A88D2DE3CD6AA37D88A5EA8A9083BB51876C4496AD02CFC934B61701BF7E';

interface NavPayload {
  active?: boolean;
  maneuver?: string;
  distanceToTurn?: number;
  turnProgress?: number;
  nextStreet?: string;
  streetName?: string;
  etaSeconds?: number;
  totalDistance?: number;
  speedKmh?: number;
  paceText?: string;
  vehicle?: string;
  arrivalTime?: string;
  speedLimit?: number;
  overspeed?: boolean;
  zoom?: number;
  heading?: number;
  northUp?: boolean;
  trailMode?: boolean;
  headingBack?: boolean;
  offRoute?: boolean;
  offRouteDist?: number;
  autoScreenOff?: boolean;
  wakeAlert?: boolean;
  nextWpName?: string;
  nextWpDist?: number;
  nextWpClimb?: number;
  climbAhead?: number;
  descentAhead?: number;
  hasElevation?: boolean;
  elevBins?: number[];
}

function formatDistance(meters?: number): string {
  if (meters === undefined || meters === null || isNaN(meters)) {
    return '--';
  }
  if (meters >= 1000) {
    return `${(meters / 1000).toFixed(1)} km`;
  }
  return `${Math.round(meters)} m`;
}

function formatEta(seconds?: number): string {
  if (seconds === undefined || seconds === null || isNaN(seconds) || seconds <= 0) {
    return '--';
  }
  const mins = Math.max(1, Math.round(seconds / 60));
  if (mins >= 60) {
    return `${Math.floor(mins / 60)}${tr('j ', '时')}${mins % 60}${tr('m', '分')}`;
  }
  return `${mins}${tr(' mnt', '分')}`;
}

function gradeColorStr(code: number): string {
  if (code >= 4) return '#FF453A';
  if (code === 3) return '#FF9F0A';
  if (code === 2) return '#FFD60A';
  return '#30D158';
}

@Entry
@Component
struct Index {
  @State isRect: boolean = false;
  @State mapUri: string = '';
  @State distTurn: string = tr('Siap', '就绪');
  @State streetName: string = tr('Buka app Android', '请打开手机应用');
  @State turnProgress: number = 15;
  @State etaText: string = tr('-- mnt', '-- 分');
  @State totalDistText: string = '-- km';
  @State arrivalClock: string = '--:--';
  @State speedText: string = tr('0 km/j', '0 km/h');
  @State paceLabel: string = '';
  @State statusText: string = tr('Menghubungkan Wear Engine...', '正在连接 Wear Engine…');
  @State speedLimit: number = 0;
  @State overspeed: boolean = false;
  @State zoom: number = 16;
  @State showTrailHud: boolean = false;
  @State wpName: string = '';
  @State wpDistText: string = '';
  @State wpClimbText: string = '';
  @State showElevGraph: boolean = false;
  @State elevAheadText: string = '';
  @State isSleeping: boolean = false;
  @State northUpLocked: boolean = false;

  private canvasSettings: RenderingContextSettings = new RenderingContextSettings(true);
  private arrowCtx: CanvasRenderingContext2D = new CanvasRenderingContext2D(this.canvasSettings);
  private compassCtx: CanvasRenderingContext2D = new CanvasRenderingContext2D(this.canvasSettings);
  private elevCtx: CanvasRenderingContext2D = new CanvasRenderingContext2D(this.canvasSettings);
  private p2pClient: wearEngine.P2pClient | undefined = undefined;
  private peerDeviceId: string = '';
  private lastManeuver: string = 'idle';
  private lastAlertKey: string = '';
  private lastOverspeedVibMs: number = 0;
  private lastCrownZoomMs: number = 0;
  private lastWakeMs: number = Date.now();
  private autoScreenOff: boolean = true;
  private preferRoadFooter: boolean = false;
  private lastElevBins: number[] = [];

  private readonly messageCallback = (msg: Uint8Array): void => {
    try {
      const decoder = util.TextDecoder.create('utf-8');
      const raw = decoder.decodeToString(msg);
      if (!raw) {
        return;
      }
      const nav = JSON.parse(raw) as NavPayload;
      this.applyNavPayload(nav);
    } catch (_e) {
      // Ignore malformed packets
    }
  };

  private readonly fileCallback = (p2pFile: wearEngine.P2pFile): void => {
    try {
      const filePath = p2pFile.file?.path;
      if (filePath && filePath.length > 0) {
        this.mapUri = fileUri.getUriFromPath(filePath);
      }
    } catch (_e) {
      // Ignore file URI error
    }
  };

  aboutToAppear(): void {
    this.lastWakeMs = Date.now();
    this.detectScreenShape();
    this.setKeepScreen(true);
    this.initWearEngine();
  }

  aboutToDisappear(): void {
    this.setKeepScreen(false);
    this.cleanupWearEngine();
  }

  private setKeepScreen(keepOn: boolean): void {
    try {
      const ctx = getContext(this) as common.UIAbilityContext;
      window.getLastWindow(ctx).then((win) => {
        win.setWindowKeepScreenOn(keepOn).catch(() => {});
      }).catch(() => {});
    } catch (_e) {
      // Ignore window API errors
    }
  }

  private setSleepMode(sleeping: boolean): void {
    if (this.isSleeping === sleeping) {
      return;
    }
    this.isSleeping = sleeping;
    if (sleeping) {
      this.setKeepScreen(false);
    } else {
      this.lastWakeMs = Date.now();
      this.setKeepScreen(true);
    }
  }

  private detectScreenShape(): void {
    try {
      const disp = display.getDefaultDisplaySync();
      this.isRect = disp.width !== disp.height;
    } catch (_e) {
      this.isRect = false;
    }
  }

  private getPeerAppInfo(): wearEngine.AppInfo {
    const fp = PHONE_FINGERPRINT.startsWith('YOUR_') ? '' : PHONE_FINGERPRINT;
    return {
      bundleName: PHONE_PKG_NAME,
      fingerprint: fp
    };
  }

  private async initWearEngine(): Promise<void> {
    if (!canIUse('SystemCapability.Health.WearEngine')) {
      this.statusText = tr('Wear Engine tidak tersedia', 'Wear Engine 不可用');
      return;
    }
    try {
      const ctx = getContext(this) as common.UIAbilityContext;
      const deviceClient = wearEngine.getDeviceClient(ctx);
      const devices = await deviceClient.getConnectedDevices();
      if (!devices || devices.length === 0) {
        this.statusText = tr('HP belum terhubung', '手机未连接');
        return;
      }
      this.peerDeviceId = devices[0].randomId;
      this.p2pClient = wearEngine.getP2pClient(ctx);

      const appParam: wearEngine.P2pAppParam = {
        remoteApp: this.getPeerAppInfo(),
        transformLocalAppInfo: false
      };
      await this.p2pClient.registerMessageReceiver(this.peerDeviceId, appParam, this.messageCallback);
      await this.p2pClient.registerFileReceiver(this.peerDeviceId, appParam, this.fileCallback);
      this.statusText = tr('Siap • Menunggu rute HP', '等待手机发送路线');
    } catch (_e) {
      this.statusText = tr('Menunggu izin Wear Engine', '等待 Wear Engine 授权');
    }
  }

  private cleanupWearEngine(): void {
    if (!this.p2pClient || !this.peerDeviceId) {
      return;
    }
    const appParam: wearEngine.P2pAppParam = {
      remoteApp: this.getPeerAppInfo(),
      transformLocalAppInfo: false
    };
    this.p2pClient.unregisterMessageReceiver(this.peerDeviceId, appParam, this.messageCallback).catch(() => {});
    this.p2pClient.unregisterFileReceiver(this.peerDeviceId, appParam, this.fileCallback).catch(() => {});
  }

  private applyNavPayload(nav: NavPayload): void {
    this.autoScreenOff = nav.autoScreenOff !== false;
    const isTrail = Boolean(nav.trailMode);
    const isHeadingBack = Boolean(nav.headingBack);
    const limit = (!isTrail && typeof nav.speedLimit === 'number') ? nav.speedLimit : 0;
    const over = Boolean(nav.overspeed && limit > 0);
    this.speedLimit = limit;
    this.overspeed = over;

    if (typeof nav.zoom === 'number' && nav.zoom >= 14 && nav.zoom <= 18) {
      this.zoom = nav.zoom;
    }
    this.northUpLocked = Boolean(nav.northUp);
    this.drawCompass(nav.heading ?? 0, this.northUpLocked);

    if (over) {
      const now = Date.now();
      if (now - this.lastOverspeedVibMs > 15000) {
        this.lastOverspeedVibMs = now;
        this.vibrateDouble();
      }
    }

    if (!nav.active) {
      this.setSleepMode(false);
      this.showTrailHud = false;
      this.showElevGraph = false;
      this.distTurn = tr('Siap', '就绪');
      this.streetName = tr('Pilih tujuan / GPX di HP', '请在手机选择目的地或 GPX');
      this.turnProgress = 10;
      this.etaText = '--';
      this.totalDistText = '--';
      this.speedText = `${Math.round(nav.speedKmh ?? 0)}${tr(' km/j', ' km/h')}`;
      this.statusText = `${vehicleName(nav.vehicle ?? 'Motor')}${tr(' • Terhubung', ' • 已连接')}`;
      if (this.lastManeuver !== 'idle') {
        this.lastManeuver = 'idle';
        this.drawManeuverArrow('idle', false);
      }
      return;
    }

    // Smart Auto Screen-Off & Wake-on-Turn
    const now = Date.now();
    if (this.autoScreenOff) {
      if (nav.wakeAlert) {
        if (this.isSleeping) {
          this.vibrateShort();
        }
        this.setSleepMode(false);
      } else if (now - this.lastWakeMs > 12000) {
        this.setSleepMode(true);
      }
    } else {
      this.setSleepMode(false);
    }

    const maneuver = nav.maneuver ?? 'straight';
    if (this.lastManeuver !== maneuver) {
      this.lastManeuver = maneuver;
      this.drawManeuverArrow(maneuver, isTrail);
    }

    const isOffRoute = Boolean(nav.offRoute);
    const isBike = nav.vehicle === 'Sepeda';
    const isHbBanner = isHeadingBack && nav.nextStreet === 'Heading back';
    if (isOffRoute) {
      this.distTurn = tr('Keluar Jalur', '偏离路线');
      this.streetName = `${tr('Kembali ', '请返回 ')}${nav.offRouteDist ?? 0}${tr(' m ke rute', ' 米回到路线')}`;
      this.overspeed = true;
      if (now - this.lastOverspeedVibMs > 15000) {
        this.lastOverspeedVibMs = now;
        this.vibrateDouble();
      }
    } else {
      this.distTurn = isHbBanner ? tr('Heading back', '返航') : formatDistance(nav.distanceToTurn);
      this.streetName = isHbBanner ? tr('Kembali ke Start', '返回起点') : (nav.nextStreet || nav.streetName || tr('Ikuti rute', '沿路线行进'));
    }
    this.turnProgress = Math.max(5, Math.min(100, nav.turnProgress ?? 20));
    this.etaText = formatEta(nav.etaSeconds);
    this.totalDistText = formatDistance(nav.totalDistance);
    this.arrivalClock = nav.arrivalTime || this.etaText;
    this.speedText = `${Math.round(nav.speedKmh ?? 0)}${tr(' km/j', ' km/h')}`;
    this.statusText = `${vehicleName(nav.vehicle ?? 'Nav')}${nav.arrivalTime ? `${tr(' • Tiba ', ' • 到达 ')}${nav.arrivalTime}` : tr(' • Aktif', ' • 导航中')}`;

    this.showTrailHud = isTrail;
    if (isTrail) {
      this.paceLabel = isBike ? `🚴 ${Math.round(nav.speedKmh ?? 0)}${tr(' km/j', ' km/h')}` : `⚡ ${nav.paceText || '--:--'}`;
      this.wpName = nav.nextWpName || (isHeadingBack ? tr('Start', '起点') : '');
      this.wpDistText = nav.nextWpName ? formatDistance(nav.nextWpDist) : '';
      this.wpClimbText = (nav.nextWpName && (nav.nextWpClimb ?? 0) > 0) ? `↑ ${nav.nextWpClimb} m` : '';
    }

    const bins = nav.elevBins ?? [];
    this.lastElevBins = bins;
    const wantElev = Boolean(nav.hasElevation && bins.length >= 4 && !this.preferRoadFooter);
    this.showElevGraph = wantElev;
    if (wantElev) {
      const showDesc = isHeadingBack && (nav.descentAhead ?? 0) > (nav.climbAhead ?? 0);
      this.elevAheadText = showDesc ? `↓ ${nav.descentAhead ?? 0} m` : `↑ ${nav.climbAhead ?? 0} m`;
      setTimeout(() => {
        this.drawElevationProfile(bins);
      }, 30);
    }

    this.checkTurnVibration(nav);
  }

  private zoomIn(): void {
    this.lastWakeMs = Date.now();
    if (this.zoom < 18) {
      this.zoom += 1;
      this.sendZoomCommand(this.zoom);
    }
  }

  private zoomOut(): void {
    this.lastWakeMs = Date.now();
    if (this.zoom > 14) {
      this.zoom -= 1;
      this.sendZoomCommand(this.zoom);
    }
  }

  private sendZoomCommand(z: number): void {
    this.statusText = `${tr('Zoom ', '缩放 ')}${z}x`;
    if (!this.p2pClient || !this.peerDeviceId) {
      return;
    }
    try {
      const encoder = new util.TextEncoder();
      const payload = encoder.encodeInto(JSON.stringify({ cmd: 'zoom', zoom: z }));
      const appParam: wearEngine.P2pAppParam = {
        remoteApp: this.getPeerAppInfo(),
        transformLocalAppInfo: false
      };
      this.p2pClient.sendMessage(this.peerDeviceId, appParam, payload).catch(() => {});
    } catch (_e) {
      // Ignore send errors
    }
  }

  private vibrateShort(): void {
    try {
      vibrator.startVibration(
        { type: 'time', duration: 180 },
        { id: 0, usage: 'alarm' }
      ).catch(() => {});
    } catch (_e) {
      // Ignore vibration errors
    }
  }

  private vibrateDouble(): void {
    this.vibrateShort();
    setTimeout(() => {
      this.vibrateShort();
    }, 350);
  }

  private checkTurnVibration(nav: NavPayload): void {
    const m = nav.maneuver ?? 'straight';
    if (m === 'straight' || m === 'idle') {
      return;
    }
    const d = nav.distanceToTurn ?? 9999;
    const stepKey = `${m}_${nav.nextStreet ?? ''}`;
    if (d <= 30 && this.lastAlertKey !== `${stepKey}_30`) {
      this.lastAlertKey = `${stepKey}_30`;
      this.setSleepMode(false);
      this.vibrateShort();
    } else if (d > 30 && d <= 120 && this.lastAlertKey !== `${stepKey}_120` && this.lastAlertKey !== `${stepKey}_30`) {
      this.lastAlertKey = `${stepKey}_120`;
      this.setSleepMode(false);
      this.vibrateShort();
    }
  }

  private toggleCompassLock(): void {
    this.lastWakeMs = Date.now();
    this.northUpLocked = !this.northUpLocked;
    this.statusText = this.northUpLocked ? tr('Kunci Utara (North-Up)', '北向上') : tr('Kompas (Heading-Up)', '朝向向上');
    this.drawCompass(0, this.northUpLocked);
    this.vibrateShort();
    if (!this.p2pClient || !this.peerDeviceId) {
      return;
    }
    try {
      const encoder = new util.TextEncoder();
      const payload = encoder.encodeInto(JSON.stringify({ cmd: 'toggleCompass' }));
      const appParam: wearEngine.P2pAppParam = {
        remoteApp: this.getPeerAppInfo(),
        transformLocalAppInfo: false
      };
      this.p2pClient.sendMessage(this.peerDeviceId, appParam, payload).catch(() => {});
    } catch (_e) {
      // Ignore send errors
    }
  }

  private drawCompass(headingDeg: number, locked: boolean = false): void {
    const ctx = this.compassCtx;
    ctx.clearRect(0, 0, 32, 32);
    ctx.fillStyle = '#CC0B121D';
    ctx.beginPath();
    ctx.arc(16, 16, 14, 0, Math.PI * 2);
    ctx.fill();
    ctx.strokeStyle = locked ? '#FFD60A' : '#486581';
    ctx.lineWidth = locked ? 2.5 : 1.5;
    ctx.stroke();

    const effDeg = locked ? 0 : -headingDeg;
    const rad = ((effDeg - 90) * Math.PI) / 180;
    const r = 9;
    const nx = 16 + Math.cos(rad) * r;
    const ny = 16 + Math.sin(rad) * r;
    const sx = 16 - Math.cos(rad) * r;
    const sy = 16 - Math.sin(rad) * r;

    ctx.strokeStyle = '#FF3B30';
    ctx.lineWidth = 3;
    ctx.beginPath();
    ctx.moveTo(16, 16);
    ctx.lineTo(nx, ny);
    ctx.stroke();

    ctx.strokeStyle = '#9FB3C8';
    ctx.lineWidth = 2;
    ctx.beginPath();
    ctx.moveTo(16, 16);
    ctx.lineTo(sx, sy);
    ctx.stroke();
  }

  private drawElevationProfile(bins: number[]): void {
    const ctx = this.elevCtx;
    const w = 180;
    const h = 48;
    ctx.clearRect(0, 0, w, h);
    if (!bins || bins.length < 4) {
      return;
    }

    const count = Math.floor(bins.length / 2);
    const padX = 6;
    const colW = Math.max(2, Math.floor((w - padX * 2) / count));
    const maxBarH = h - 8;

    for (let i = 0; i < count; i++) {
      const hPct = Math.max(8, Math.min(100, bins[i * 2] ?? 15));
      const grade = bins[i * 2 + 1] ?? 1;
      const barH = Math.max(3, Math.round((hPct / 100) * maxBarH));
      ctx.fillStyle = gradeColorStr(grade);
      ctx.fillRect(padX + i * colW, h - barH, colW + 1, barH);
    }

    const firstPct = Math.max(8, Math.min(100, bins[0] ?? 20));
    const pinTop = Math.max(4, h - Math.round((firstPct / 100) * maxBarH) - 10);
    ctx.strokeStyle = '#FFFFFF';
    ctx.lineWidth = 2;
    ctx.beginPath();
    ctx.moveTo(padX + 2, pinTop);
    ctx.lineTo(padX + 2, h);
    ctx.stroke();
    ctx.fillStyle = '#FFFFFF';
    ctx.beginPath();
    ctx.arc(padX + 2, pinTop, 3, 0, Math.PI * 2);
    ctx.fill();
  }

  private drawLine(x1: number, y1: number, x2: number, y2: number): void {
    this.arrowCtx.beginPath();
    this.arrowCtx.moveTo(x1, y1);
    this.arrowCtx.lineTo(x2, y2);
    this.arrowCtx.stroke();
  }

  private drawManeuverArrow(maneuver: string, isTrail: boolean): void {
    const ctx = this.arrowCtx;
    ctx.clearRect(0, 0, 40, 40);
    const col = isTrail ? '#FFFFFF' : '#00FF88';
    ctx.strokeStyle = col;
    ctx.fillStyle = col;
    ctx.lineWidth = 3.5;
    ctx.lineCap = 'round';
    ctx.lineJoin = 'round';

    if (maneuver === 'idle') {
      ctx.fillStyle = '#00E5FF';
      ctx.beginPath();
      ctx.arc(20, 20, 6, 0, Math.PI * 2);
      ctx.fill();
      return;
    }
    if (maneuver === 'arrive') {
      ctx.strokeStyle = '#FFC107';
      this.drawLine(11, 7, 11, 34);
      ctx.fillStyle = '#00FF88';
      ctx.fillRect(13, 7, 18, 12);
      return;
    }
    if (maneuver === 'turn-left') {
      this.drawLine(28, 34, 28, 17);
      this.drawLine(28, 17, 9, 17);
      this.drawLine(9, 17, 16, 10);
      this.drawLine(9, 17, 16, 24);
      return;
    }
    if (maneuver === 'turn-right') {
      this.drawLine(12, 34, 12, 17);
      this.drawLine(12, 17, 31, 17);
      this.drawLine(31, 17, 24, 10);
      this.drawLine(31, 17, 24, 24);
      return;
    }
    if (maneuver === 'slight-left') {
      this.drawLine(26, 34, 26, 22);
      this.drawLine(26, 22, 11, 9);
      this.drawLine(11, 9, 20, 9);
      this.drawLine(11, 9, 11, 18);
      return;
    }
    if (maneuver === 'slight-right') {
      this.drawLine(14, 34, 14, 22);
      this.drawLine(14, 22, 29, 9);
      this.drawLine(29, 9, 20, 9);
      this.drawLine(29, 9, 29, 18);
      return;
    }
    if (maneuver === 'sharp-left') {
      this.drawLine(29, 34, 29, 11);
      this.drawLine(29, 11, 9, 28);
      this.drawLine(9, 28, 18, 28);
      this.drawLine(9, 28, 10, 19);
      return;
    }
    if (maneuver === 'sharp-right') {
      this.drawLine(11, 34, 11, 11);
      this.drawLine(11, 11, 31, 28);
      this.drawLine(31, 28, 22, 28);
      this.drawLine(31, 28, 30, 19);
      return;
    }
    if (maneuver === 'uturn') {
      this.drawLine(28, 34, 28, 15);
      ctx.beginPath();
      ctx.arc(20, 15, 7, 0, Math.PI, true);
      ctx.stroke();
      this.drawLine(13, 15, 13, 30);
      this.drawLine(13, 30, 7, 23);
      this.drawLine(13, 30, 19, 23);
      return;
    }
    if (maneuver === 'roundabout') {
      this.drawLine(20, 35, 20, 27);
      ctx.beginPath();
      ctx.arc(20, 19, 7, 0, Math.PI * 2);
      ctx.stroke();
      this.drawLine(20, 12, 20, 6);
      this.drawLine(20, 6, 15, 11);
      this.drawLine(20, 6, 25, 11);
      return;
    }
    this.drawLine(20, 34, 20, 8);
    this.drawLine(20, 8, 12, 16);
    this.drawLine(20, 8, 28, 16);
  }

  build() {
    Stack({ alignContent: Alignment.Center }) {
      // 1. Full-screen real OpenStreetMap rendered by Android Companion
      if (this.mapUri.length > 0) {
        Image(this.mapUri)
          .width('100%')
          .height('100%')
          .objectFit(ImageFit.Cover)
          .syncLoad(true)
      }

      // 2. Top HUD: Maneuver arrow + distance + yellow progress bar
      Column() {
        Row({ space: 6 }) {
          Canvas(this.arrowCtx)
            .width(40)
            .height(40)
            .onReady(() => {
              this.drawManeuverArrow(this.lastManeuver, this.showTrailHud);
            })

          Column({ space: 1 }) {
            Text(this.distTurn)
              .fontSize(19)
              .fontWeight(FontWeight.Bold)
              .fontColor('#FFFFFF')
              .maxLines(1)
              .textOverflow({ overflow: TextOverflow.Ellipsis })
            Text(this.streetName)
              .fontSize(11)
              .fontColor('#9FB3C8')
              .maxLines(1)
              .textOverflow({ overflow: TextOverflow.Ellipsis })
          }
          .layoutWeight(1)
          .alignItems(HorizontalAlign.Start)
        }
        .width('100%')
        .padding({
          top: this.isRect ? 6 : 16,
          bottom: 4,
          left: this.isRect ? 12 : 34,
          right: this.isRect ? 12 : 34
        })
        .backgroundColor('#D905090F')

        // Yellow turn progress bar (centered for circular watches)
        Row() {
          Stack({ alignContent: Alignment.Start }) {
            Row()
              .width('100%')
              .height(4)
              .borderRadius(2)
              .backgroundColor('#243B53')
            Row()
              .width(`${this.turnProgress}%`)
              .height(4)
              .borderRadius(2)
              .backgroundColor('#FFD60A')
          }
          .width('56%')
          .height(4)
        }
        .width('100%')
        .justifyContent(FlexAlign.Center)
        .padding({ bottom: 4 })
        .backgroundColor('#D905090F')

        Divider()
          .color(this.overspeed ? '#FF3B30' : '#1E344D')
          .strokeWidth(1.5)
      }
      .width('100%')
      .position({ x: 0, y: 0 })

      // 3a. Left Trail Overlay: Pace + Next Waypoint & Climb
      if (this.showTrailHud) {
        Column({ space: 2 }) {
          if (this.paceLabel.length > 0) {
            Text(this.paceLabel)
              .fontSize(12)
              .fontWeight(FontWeight.Bold)
              .fontColor('#00E5FF')
          }
          if (this.wpName.length > 0) {
            Text(this.wpName)
              .fontSize(13)
              .fontWeight(FontWeight.Bold)
              .fontColor('#FFFFFF')
              .maxLines(1)
              .textOverflow({ overflow: TextOverflow.Ellipsis })
          }
          if (this.wpDistText.length > 0) {
            Text(this.wpDistText)
              .fontSize(12)
              .fontColor('#E2E8F0')
          }
          if (this.wpClimbText.length > 0) {
            Text(this.wpClimbText)
              .fontSize(12)
              .fontWeight(FontWeight.Bold)
              .fontColor('#00FF88')
          }
        }
        .alignItems(HorizontalAlign.Start)
        .width('42%')
        .position({ x: this.isRect ? 8 : 16, y: '31%' })
      }

      // 3b. Left Speed Limit Road Sign Badge (Road mode)
      if (!this.showTrailHud && this.speedLimit > 0) {
        Column() {
          Text(`${this.speedLimit}`)
            .fontSize(15)
            .fontWeight(FontWeight.Bold)
            .fontColor('#111111')
        }
        .width(42)
        .height(42)
        .borderRadius(21)
        .backgroundColor('#FFFFFF')
        .border({ width: 4, color: this.overspeed ? '#FF1744' : '#D50000' })
        .justifyContent(FlexAlign.Center)
        .alignItems(HorizontalAlign.Center)
        .position({ x: this.isRect ? 8 : 14, y: '41%' })
      }

      // 4a. Right Mini Compass + Finish Distance & Arrival Clock (Trail mode)
      Column({ space: 3 }) {
        Canvas(this.compassCtx)
          .width(32)
          .height(32)
          .onReady(() => {
            this.drawCompass(0, this.northUpLocked);
          })
          .onClick(() => {
            this.toggleCompassLock();
          })

        if (this.showTrailHud) {
          Text(this.totalDistText)
            .fontSize(12)
            .fontWeight(FontWeight.Bold)
            .fontColor('#00FF88')
          Text(this.arrivalClock)
            .fontSize(12)
            .fontColor('#FFFFFF')
        }
      }
      .alignItems(HorizontalAlign.End)
      .position({ x: this.isRect ? '72%' : '69%', y: '29%' })

      // 4b. Right zoom + / - buttons (in addition to Digital Crown)
      Column({ space: 6 }) {
        Button('+')
          .width(34)
          .height(34)
          .fontSize(18)
          .fontWeight(FontWeight.Bold)
          .fontColor('#FFFFFF')
          .backgroundColor('#CC0B121D')
          .border({ width: 1.5, color: '#00E5FF' })
          .borderRadius(17)
          .onClick(() => this.zoomIn())

        Button('-')
          .width(34)
          .height(34)
          .fontSize(18)
          .fontWeight(FontWeight.Bold)
          .fontColor('#FFFFFF')
          .backgroundColor('#CC0B121D')
          .border({ width: 1.5, color: '#00E5FF' })
          .borderRadius(17)
          .onClick(() => this.zoomOut())
      }
      .position({ x: this.isRect ? '82%' : '81%', y: '49%' })

      // 5. Bottom HUD: Steepness Elevation Graph OR Classic Road Telemetry (tap to toggle)
      Column() {
        Divider()
          .color(this.overspeed ? '#FF3B30' : '#1E344D')
          .strokeWidth(1.5)

        if (this.showElevGraph) {
          Stack({ alignContent: Alignment.Bottom }) {
            Canvas(this.elevCtx)
              .width(180)
              .height(48)
              .onReady(() => {
                this.drawElevationProfile(this.lastElevBins);
              })
            Text(this.elevAheadText)
              .fontSize(15)
              .fontWeight(FontWeight.Bold)
              .fontColor('#FFFFFF')
              .margin({ bottom: 4 })
          }
          .width('100%')
          .padding({ top: 3, bottom: this.isRect ? 6 : 16 })
          .backgroundColor('#E605090F')
        } else {
          Column({ space: 2 }) {
            Row() {
              Text(this.etaText)
                .fontSize(14)
                .fontWeight(FontWeight.Bold)
                .fontColor('#00FF88')
                .layoutWeight(1)
                .textAlign(TextAlign.Start)
              Text(this.totalDistText)
                .fontSize(13)
                .fontColor('#E2E8F0')
                .layoutWeight(1)
                .textAlign(TextAlign.Center)
              Text(this.speedText)
                .fontSize(13)
                .fontWeight(FontWeight.Bold)
                .fontColor(this.overspeed ? '#FF3B30' : '#00E5FF')
                .layoutWeight(1)
                .textAlign(TextAlign.End)
            }
            .width('100%')

            Text(this.statusText)
              .fontSize(11)
              .fontColor('#94A3B8')
              .maxLines(1)
              .textOverflow({ overflow: TextOverflow.Ellipsis })
              .textAlign(TextAlign.Center)
          }
          .width('100%')
          .padding({
            top: 5,
            bottom: this.isRect ? 8 : 20,
            left: this.isRect ? 12 : 34,
            right: this.isRect ? 12 : 34
          })
          .backgroundColor('#E605090F')
        }
      }
      .width('100%')
      .position({ x: 0, y: this.isRect ? '76%' : '73%' })
      .onClick(() => {
        this.lastWakeMs = Date.now();
        this.preferRoadFooter = !this.preferRoadFooter;
        this.showElevGraph = !this.preferRoadFooter && this.lastElevBins.length >= 4;
        if (this.showElevGraph) {
          setTimeout(() => {
            this.drawElevationProfile(this.lastElevBins);
          }, 30);
        }
      })

      // 6. AMOLED Auto Screen-Off Battery Saver Curtain
      if (this.isSleeping) {
        Column({ space: 4 }) {
          Text(tr('Hemat Baterai', '省电模式'))
            .fontSize(15)
            .fontWeight(FontWeight.Bold)
            .fontColor('#334E68')
          Text(tr('Ketuk / Tunggu Belokan', '轻触或等待转弯'))
            .fontSize(11)
            .fontColor('#243B53')
        }
        .width('100%')
        .height('100%')
        .backgroundColor('#000000')
        .justifyContent(FlexAlign.Center)
        .alignItems(HorizontalAlign.Center)
        .onClick(() => {
          this.setSleepMode(false);
        })
      }
    }
    .width('100%')
    .height('100%')
    .backgroundColor('#05080D')
    .focusable(true)
    .defaultFocus(true)
    .onDigitalCrown((event: CrownEvent) => {
      if (this.isSleeping) {
        this.setSleepMode(false);
        return;
      }
      const now = Date.now();
      if (now - this.lastCrownZoomMs < 350) {
        return;
      }
      if (event.degree > 2) {
        this.lastCrownZoomMs = now;
        this.zoomIn();
      } else if (event.degree < -2) {
        this.lastCrownZoomMs = now;
        this.zoomOut();
      }
    })
  }
}
