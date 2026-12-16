import React, {useEffect, useRef, useState} from 'react';
import {
  Bluetooth,
  ExternalLink,
  Gamepad2,
  Headphones,
  Info,
  Keyboard,
  Mouse,
  RefreshCw,
  ShieldAlert,
  SlidersHorizontal,
  Smartphone,
} from 'lucide-react';

interface SimDevice {
  id: string;
  name: string;
  category: 'headset' | 'keyboard' | 'mouse' | 'gamepad';
  battery: number | null;
}

type FloatingSize = 'small' | 'medium' | 'large';
type InitialPosition = 'top_left' | 'top_right' | 'bottom_left' | 'bottom_right';
type BgColor = 'black' | 'white' | 'blue' | 'transparent';

interface SimFloatingSettings {
  opacity: number;
  size: FloatingSize;
  draggable: boolean;
  autoHide: boolean;
  autoHideDelaySec: number;
  initialPosition: InitialPosition;
  showOnLockScreen: boolean;
  bgColor: BgColor;
}

const DEFAULT_SETTINGS: SimFloatingSettings = {
  opacity: 90,
  size: 'medium',
  draggable: true,
  autoHide: false,
  autoHideDelaySec: 5,
  initialPosition: 'top_right',
  showOnLockScreen: false,
  bgColor: 'black',
};

const INITIAL_DEVICES: SimDevice[] = [
  {id: '1', name: 'Sony WH-1000XM5', category: 'headset', battery: 85},
  {id: '2', name: 'Keychron K2 Pro', category: 'keyboard', battery: 72},
  {id: '3', name: 'Logitech MX Master 3S', category: 'mouse', battery: 15},
  {id: '4', name: 'Xbox Wireless Controller', category: 'gamepad', battery: null},
];

const PERMISSION_STEPS = [
  {
    title: 'Izin Bluetooth Diperlukan',
    perm: 'BLUETOOTH_SCAN, BLUETOOTH_CONNECT, BLUETOOTH_ADVERTISE',
    desc: 'BlueBatt membutuhkan izin Bluetooth untuk membaca baterai headset, keyboard, mouse, dan gamepad Anda.',
    target: 'Settings.ACTION_APPLICATION_DETAILS_SETTINGS',
  },
  {
    title: 'Izin Lokasi Diperlukan',
    perm: 'ACCESS_FINE_LOCATION',
    desc: 'Izin lokasi diperlukan oleh sistem Android untuk memindai perangkat Bluetooth Low Energy (BLE).',
    target: 'Settings.ACTION_APPLICATION_DETAILS_SETTINGS',
  },
  {
    title: 'Izin Notifikasi Diperlukan',
    perm: 'POST_NOTIFICATIONS',
    desc: 'Izin notifikasi diperlukan agar Foreground Service Floating Baterai dan Keyboard tetap berjalan stabil.',
    target: 'Settings.ACTION_APPLICATION_DETAILS_SETTINGS',
  },
  {
    title: 'Izin Overlay Diperlukan',
    perm: 'SYSTEM_ALERT_WINDOW',
    desc: 'Aktifkan izin tampil di atas aplikasi lain agar bubble Floating Baterai dan Keyboard bisa muncul.',
    target: 'Settings.ACTION_MANAGE_OVERLAY_PERMISSION',
  },
  {
    title: 'Izin Aksesibilitas Keyboard',
    perm: 'BIND_ACCESSIBILITY_SERVICE',
    desc: 'Aktifkan layanan Aksesibilitas BlueBatt agar keystroke keyboard Bluetooth terbaca realtime.',
    target: 'Settings.ACTION_ACCESSIBILITY_SETTINGS',
  },
];

export const PhoneSimulator: React.FC = () => {
  const [activeTab, setActiveTab] = useState<'beranda' | 'tentang'>('beranda');
  const [devices, setDevices] = useState<SimDevice[]>(INITIAL_DEVICES);
  const [isScanning, setIsScanning] = useState(false);

  const [floatingBatteryOn, setFloatingBatteryOn] = useState(true);
  const [floatingKeyboardOn, setFloatingKeyboardOn] = useState(true);
  const [settingsOpen, setSettingsOpen] = useState(false);
  const [settings, setSettings] = useState<SimFloatingSettings>(DEFAULT_SETTINGS);

  const [batteryMinimized, setBatteryMinimized] = useState(false);
  const [keyboardMinimized, setKeyboardMinimized] = useState(false);

  // Floating positions inside 360x680 viewport
  const [batteryPos, setBatteryPos] = useState({x: 225, y: 74});
  const [keyboardPos, setKeyboardPos] = useState({x: 16, y: 132});

  // Keystroke tester state
  const [lastCombo, setLastCombo] = useState('Shift + S');
  const [keyHistory, setKeyHistory] = useState('aku');

  // Permission dialog state
  const [permDialogIdx, setPermDialogIdx] = useState<number | null>(null);
  const [permNotice, setPermNotice] = useState<string | null>(null);

  const phoneRef = useRef<HTMLDivElement>(null);
  const dragTargetRef = useRef<{
    target: 'battery' | 'keyboard';
    startX: number;
    startY: number;
    origX: number;
    origY: number;
  } | null>(null);

  // Auto-hide simulation
  useEffect(() => {
    if (!settings.autoHide) {
      setBatteryMinimized(false);
      setKeyboardMinimized(false);
      return;
    }
    const timer = window.setTimeout(() => {
      if (floatingBatteryOn) setBatteryMinimized(true);
      if (floatingKeyboardOn) setKeyboardMinimized(true);
    }, settings.autoHideDelaySec * 1000);
    return () => window.clearTimeout(timer);
  }, [settings.autoHide, settings.autoHideDelaySec, floatingBatteryOn, floatingKeyboardOn, lastCombo, keyHistory]);

  // Apply initial position changes
  const applyInitialPosition = (pos: InitialPosition) => {
    const coords = {
      top_left: {bx: 14, by: 72, kx: 14, ky: 122},
      top_right: {bx: 225, by: 72, kx: 130, ky: 122},
      bottom_left: {bx: 14, by: 540, kx: 14, ky: 468},
      bottom_right: {bx: 225, by: 540, kx: 130, ky: 468},
    }[pos];
    setBatteryPos({x: coords.bx, y: coords.by});
    setKeyboardPos({x: coords.kx, y: coords.ky});
  };

  // Global physical keyboard listener when Floating Keyboard is ON
  useEffect(() => {
    if (!floatingKeyboardOn) return;
    const handleKeyDown = (e: KeyboardEvent) => {
      const target = e.target as HTMLElement | null;
      if (target && (target.tagName === 'INPUT' || target.tagName === 'TEXTAREA')) return;

      const mods: string[] = [];
      if (e.ctrlKey) mods.push('Ctrl');
      if (e.altKey) mods.push('Alt');
      if (e.shiftKey) mods.push('Shift');
      if (e.metaKey) mods.push('Win');

      if (['Shift', 'Control', 'Alt', 'Meta'].includes(e.key)) {
        setLastCombo(e.key === 'Control' ? 'Ctrl' : e.key === 'Meta' ? 'Win' : e.key);
        return;
      }

      let keyLabel = e.key;
      if (e.key === ' ') keyLabel = 'Space';
      else if (e.key === 'ArrowLeft') keyLabel = '←';
      else if (e.key === 'ArrowRight') keyLabel = '→';
      else if (e.key === 'ArrowUp') keyLabel = '↑';
      else if (e.key === 'ArrowDown') keyLabel = '↓';
      else if (e.key === 'Escape') keyLabel = 'Esc';
      else if (e.key.length === 1 && mods.length > 0) keyLabel = e.key.toUpperCase();

      const fullLabel = mods.length > 0 ? `${mods.join(' + ')} + ${keyLabel}` : keyLabel;
      setKeyboardMinimized(false);

      if (e.key === 'Backspace' && mods.length === 0) {
        setKeyHistory((prev) => {
          const next = prev.slice(0, -1);
          setLastCombo(next || 'Backspace');
          return next;
        });
      } else if ((e.key === ' ' || e.key === 'Enter' || e.key === 'Tab') && !e.ctrlKey && !e.altKey && !e.metaKey) {
        setKeyHistory('');
        setLastCombo(e.key === ' ' ? 'Space' : e.key);
      } else if (e.key.length === 1 && !e.ctrlKey && !e.altKey && !e.metaKey) {
        setKeyHistory((prev) => {
          const next = (prev + e.key).slice(-30);
          setLastCombo(mods.length > 0 ? fullLabel : next);
          return next;
        });
      } else {
        setLastCombo(fullLabel);
      }
    };

    window.addEventListener('keydown', handleKeyDown);
    return () => window.removeEventListener('keydown', handleKeyDown);
  }, [floatingKeyboardOn]);

  const handleScan = () => {
    setIsScanning(true);
    window.setTimeout(() => {
      setDevices((prev) =>
        prev.map((d) => {
          if (d.battery === null) return d;
          const delta = Math.floor(Math.random() * 5) - 2;
          const next = Math.max(8, Math.min(100, d.battery + delta));
          return {...d, battery: next};
        }),
      );
      setIsScanning(false);
    }, 500);
  };

  const triggerTestKey = (label: string, append?: string, isBackspace?: boolean) => {
    setKeyboardMinimized(false);
    if (isBackspace) {
      setKeyHistory((prev) => {
        const next = prev.slice(0, -1);
        setLastCombo(next || 'Backspace');
        return next;
      });
    } else if (label === 'Space' || label === 'Enter') {
      setKeyHistory('');
      setLastCombo(label);
    } else if (append !== undefined) {
      setKeyHistory((prev) => {
        const next = (prev + append).slice(-30);
        setLastCombo(label.includes('+') ? label : next);
        return next;
      });
    } else {
      setLastCombo(label);
    }
  };

  const handlePointerDown = (target: 'battery' | 'keyboard', e: React.PointerEvent) => {
    if (target === 'battery' && batteryMinimized) {
      setBatteryMinimized(false);
      return;
    }
    if (target === 'keyboard' && keyboardMinimized) {
      setKeyboardMinimized(false);
      return;
    }
    if (!settings.draggable) return;
    e.currentTarget.setPointerCapture(e.pointerId);
    const current = target === 'battery' ? batteryPos : keyboardPos;
    dragTargetRef.current = {
      target,
      startX: e.clientX,
      startY: e.clientY,
      origX: current.x,
      origY: current.y,
    };
  };

  const handlePointerMove = (e: React.PointerEvent) => {
    const drag = dragTargetRef.current;
    if (!drag || !settings.draggable) return;
    const dx = e.clientX - drag.startX;
    const dy = e.clientY - drag.startY;
    const nextX = Math.max(8, Math.min(250, drag.origX + dx));
    const nextY = Math.max(40, Math.min(590, drag.origY + dy));
    if (drag.target === 'battery') {
      setBatteryPos({x: nextX, y: nextY});
    } else {
      setKeyboardPos({x: nextX, y: nextY});
    }
  };

  const handlePointerUp = () => {
    dragTargetRef.current = null;
  };

  const getBubbleColorClasses = (bg: BgColor) => {
    switch (bg) {
      case 'white':
        return 'bg-white/95 text-slate-900 border-slate-300 shadow-md';
      case 'blue':
        return 'bg-blue-700/95 text-white border-blue-300/60 shadow-md';
      case 'transparent':
        return 'bg-black/30 text-white border-white/50 backdrop-blur-sm';
      case 'black':
      default:
        return 'bg-slate-900/95 text-white border-white/25 shadow-md';
    }
  };

  const getSizeClasses = (size: FloatingSize) => {
    switch (size) {
      case 'small':
        return {pad: 'px-2.5 py-1', combo: 'text-xs', sub: 'text-[10px]'};
      case 'large':
        return {pad: 'px-4 py-2.5', combo: 'text-base', sub: 'text-xs'};
      case 'medium':
      default:
        return {pad: 'px-3.5 py-1.5', combo: 'text-sm', sub: 'text-[11px]'};
    }
  };

  const sizeStyle = getSizeClasses(settings.size);
  const bubbleColorClass = getBubbleColorClasses(settings.bgColor);

  const renderDeviceIcon = (cat: SimDevice['category']) => {
    switch (cat) {
      case 'headset':
        return <Headphones className="w-5 h-5 text-blue-600" />;
      case 'keyboard':
        return <Keyboard className="w-5 h-5 text-blue-600" />;
      case 'mouse':
        return <Mouse className="w-5 h-5 text-blue-600" />;
      case 'gamepad':
        return <Gamepad2 className="w-5 h-5 text-blue-600" />;
    }
  };

  const primaryBattery = devices.find((d) => d.battery !== null)?.battery ?? 85;

  return (
    <div className="flex flex-col items-center">
      {/* Simulator Action Strip */}
      <div className="w-full max-w-[360px] mb-3 flex items-center justify-between gap-2">
        <span className="text-xs font-medium text-slate-500">Preview Interaktif Android</span>
        <button
          type="button"
          onClick={() => setPermDialogIdx(0)}
          className="inline-flex items-center gap-1.5 px-3 py-1.5 text-xs font-medium text-blue-700 bg-blue-50 border border-blue-200 rounded-lg hover:bg-blue-100 transition-colors whitespace-nowrap shrink-0"
        >
          <ShieldAlert className="w-3.5 h-3.5" />
          Simulasi Pop Up Izin
        </button>
      </div>

      {/* Phone Frame */}
      <div
        ref={phoneRef}
        className="relative w-[360px] h-[680px] rounded-[36px] border-[8px] border-slate-900 bg-slate-50 shadow-xl overflow-hidden flex flex-col select-none"
      >
        {/* Android Status Bar */}
        <div className="h-7 bg-white px-5 flex items-center justify-between text-[11px] font-medium text-slate-700 border-b border-slate-100 shrink-0">
          <span className="tabular-nums">12:08</span>
          <div className="flex items-center gap-2 text-slate-500">
            <Bluetooth className="w-3 h-3 text-blue-600" />
            <span className="tabular-nums">100%</span>
          </div>
        </div>

        {activeTab === 'beranda' ? (
          <>
            {/* Top Header */}
            <div className="bg-white px-4 py-3 border-b border-slate-200 flex items-center justify-between shrink-0">
              <div>
                <div className="text-xl font-bold text-slate-900 leading-tight">BlueBatt</div>
                <div className="text-xs text-slate-500 tabular-nums">v1.0.5</div>
              </div>
              <button
                type="button"
                onClick={handleScan}
                className="inline-flex items-center gap-1.5 px-5 py-2.5 bg-blue-600 hover:bg-blue-700 active:scale-[0.98] text-white text-sm font-semibold rounded-xl transition-all"
              >
                <RefreshCw className={`w-4 h-4 ${isScanning ? 'animate-spin' : ''}`} />
                {isScanning ? 'Scanning' : 'Scan'}
              </button>
            </div>

            {/* Scrollable Body */}
            <div className="flex-1 overflow-y-auto p-3.5 space-y-2.5">
              <div className="text-xs font-semibold text-slate-600">
                Perangkat Bluetooth Terhubung &amp; Pairing
              </div>

              {devices.map((device) => {
                const isLow = device.battery !== null && device.battery < 20;
                return (
                  <div
                    key={device.id}
                    className={`rounded-2xl border p-3.5 flex items-center gap-3 transition-colors ${
                      isLow
                        ? 'bg-[#FFE4E8] border-rose-200'
                        : 'bg-white border-slate-200'
                    }`}
                  >
                    <div className="w-10 h-10 rounded-full bg-blue-50 flex items-center justify-center shrink-0">
                      {renderDeviceIcon(device.category)}
                    </div>
                    <div className="flex-1 min-w-0">
                      <div className="text-sm font-semibold text-slate-900 truncate">
                        {device.name}
                      </div>
                      {device.battery !== null && (
                        <div className="mt-1.5 h-1.5 w-full bg-slate-200 rounded-full overflow-hidden">
                          <div
                            className={`h-full rounded-full ${
                              isLow ? 'bg-rose-600' : 'bg-blue-600'
                            }`}
                            style={{width: `${device.battery}%`}}
                          />
                        </div>
                      )}
                    </div>
                    <div className="text-right shrink-0">
                      {device.battery !== null ? (
                        <span
                          className={`text-xl font-bold tabular-nums ${
                            isLow ? 'text-rose-800' : 'text-slate-900'
                          }`}
                        >
                          {device.battery}%
                        </span>
                      ) : (
                        <span className="block max-w-[105px] text-[11px] leading-tight text-slate-500">
                          Tidak support info baterai
                        </span>
                      )}
                    </div>
                  </div>
                );
              })}

              {/* 2 Simple Toggles + Pengaturan Floating */}
              <div className="bg-white rounded-2xl border border-slate-200 p-3.5 space-y-3 mt-2">
                <div className="text-xs font-semibold text-slate-900">Mode Floating</div>

                <div className="flex items-center justify-between">
                  <span className="text-sm text-slate-800">Floating Baterai</span>
                  <button
                    type="button"
                    role="switch"
                    aria-checked={floatingBatteryOn}
                    onClick={() => setFloatingBatteryOn((v) => !v)}
                    className={`w-11 h-6 rounded-full transition-colors p-0.5 ${
                      floatingBatteryOn ? 'bg-blue-600' : 'bg-slate-300'
                    }`}
                  >
                    <div
                      className={`w-5 h-5 rounded-full bg-white shadow transition-transform ${
                        floatingBatteryOn ? 'translate-x-5' : 'translate-x-0'
                      }`}
                    />
                  </button>
                </div>

                <div className="h-px bg-slate-100" />

                <div className="flex items-center justify-between">
                  <span className="text-sm text-slate-800">Floating Keyboard</span>
                  <button
                    type="button"
                    role="switch"
                    aria-checked={floatingKeyboardOn}
                    onClick={() => setFloatingKeyboardOn((v) => !v)}
                    className={`w-11 h-6 rounded-full transition-colors p-0.5 ${
                      floatingKeyboardOn ? 'bg-blue-600' : 'bg-slate-300'
                    }`}
                  >
                    <div
                      className={`w-5 h-5 rounded-full bg-white shadow transition-transform ${
                        floatingKeyboardOn ? 'translate-x-5' : 'translate-x-0'
                      }`}
                    />
                  </button>
                </div>

                <button
                  type="button"
                  onClick={() => setSettingsOpen(true)}
                  className="w-full py-2.5 px-3 border border-blue-600 text-blue-600 hover:bg-blue-50 rounded-xl text-sm font-medium flex items-center justify-center gap-2 transition-colors"
                >
                  <SlidersHorizontal className="w-4 h-4" />
                  Pengaturan Floating
                </button>
              </div>

              {/* Quick Interactive Keyboard Tester Helper inside Simulator */}
              {floatingKeyboardOn && (
                <div className="bg-white rounded-2xl border border-slate-200 p-3 space-y-2">
                  <div className="text-[11px] font-medium text-slate-500">
                    Tes Tombol Keyboard (atau ketik langsung di keyboard PC):
                  </div>
                  <div className="flex flex-wrap gap-1.5">
                    <button
                      type="button"
                      onClick={() => triggerTestKey('a', 'a')}
                      className="px-2 py-1 text-[11px] font-mono bg-slate-100 hover:bg-slate-200 rounded border border-slate-200"
                    >
                      a
                    </button>
                    <button
                      type="button"
                      onClick={() => triggerTestKey('Shift + S', 'S')}
                      className="px-2 py-1 text-[11px] font-mono bg-slate-100 hover:bg-slate-200 rounded border border-slate-200"
                    >
                      Shift + S
                    </button>
                    <button
                      type="button"
                      onClick={() => triggerTestKey('Ctrl + ←')}
                      className="px-2 py-1 text-[11px] font-mono bg-slate-100 hover:bg-slate-200 rounded border border-slate-200"
                    >
                      Ctrl + ←
                    </button>
                    <button
                      type="button"
                      onClick={() => triggerTestKey('Alt + Tab')}
                      className="px-2 py-1 text-[11px] font-mono bg-slate-100 hover:bg-slate-200 rounded border border-slate-200"
                    >
                      Alt + Tab
                    </button>
                    <button
                      type="button"
                      onClick={() => triggerTestKey('Space', ' ')}
                      className="px-2 py-1 text-[11px] font-mono bg-slate-100 hover:bg-slate-200 rounded border border-slate-200"
                    >
                      Space
                    </button>
                    <button
                      type="button"
                      onClick={() => triggerTestKey('Enter', ' ↵ ')}
                      className="px-2 py-1 text-[11px] font-mono bg-slate-100 hover:bg-slate-200 rounded border border-slate-200"
                    >
                      Enter
                    </button>
                    <button
                      type="button"
                      onClick={() => triggerTestKey('Backspace', undefined, true)}
                      className="px-2 py-1 text-[11px] font-mono bg-rose-50 text-rose-700 hover:bg-rose-100 rounded border border-rose-200"
                    >
                      Backspace
                    </button>
                  </div>
                </div>
              )}

              <div className="text-center text-xs text-slate-400 pt-1 pb-2 tabular-nums">
                BlueBatt v1.0.5
              </div>
            </div>
          </>
        ) : (
          /* Tab Tentang */
          <div className="flex-1 overflow-y-auto p-4 space-y-3">
            <div className="flex flex-col items-center py-3">
              <div className="w-14 h-14 rounded-full bg-blue-600 flex items-center justify-center text-white shadow-sm">
                <Bluetooth className="w-7 h-7" />
              </div>
              <div className="mt-2.5 text-xl font-bold text-slate-900">BlueBatt</div>
              <div className="text-xs font-semibold text-blue-600 tabular-nums">
                Versi 1.0.5 (Build 5)
              </div>
            </div>

            <div className="bg-white rounded-2xl border border-slate-200 p-3.5">
              <div className="text-sm font-bold text-slate-900">Tentang Aplikasi Ini</div>
              <p className="mt-1.5 text-xs text-slate-600 leading-relaxed">
                BlueBatt adalah aplikasi untuk melihat persentase baterai perangkat Bluetooth seperti
                headset, keyboard, mouse, dan gamepad secara realtime. Aplikasi ini juga dilengkapi
                fitur floating untuk memantau baterai dan mengetes keyboard tanpa harus membuka
                aplikasi.
              </p>
            </div>

            <div className="bg-white rounded-2xl border border-slate-200 p-3.5">
              <div className="text-sm font-bold text-slate-900">Cara Kerja</div>
              <ol className="mt-1.5 space-y-1.5 text-xs text-slate-600 leading-relaxed">
                <li>1. Aplikasi akan scan dan connect ke device Bluetooth yang sudah di-pairing.</li>
                <li>
                  2. Aplikasi membaca data baterai lewat BLE Battery Service (0x180F), HID Profile,
                  dan HFP.
                </li>
                <li>
                  3. Untuk keyboard, aplikasi menggunakan Accessibility Service untuk menangkap
                  keystroke dan menampilkannya di floating window.
                </li>
                <li>
                  4. Floating window menggunakan Overlay Service agar tetap tampil di atas aplikasi
                  lain.
                </li>
              </ol>
            </div>

            <div className="bg-white rounded-2xl border border-slate-200 p-3.5">
              <div className="text-[11px] text-slate-400">Author</div>
              <div className="text-sm font-bold text-slate-900">harissabtulibur</div>
              <a
                href="https://github.com/harissabtulibur/BlueBatt/releases"
                target="_blank"
                rel="noreferrer"
                className="mt-3 w-full py-2.5 px-3 bg-blue-600 hover:bg-blue-700 text-white rounded-xl text-xs font-semibold flex items-center justify-center gap-1.5 transition-colors"
              >
                <ExternalLink className="w-3.5 h-3.5" />
                Cek Update di GitHub
              </a>
            </div>

            <div className="text-center text-xs text-slate-400 py-1">
              © 2026 harissabtulibur - BlueBatt
            </div>
          </div>
        )}

        {/* Bottom 2-Tab Navigation */}
        <div className="h-14 bg-white border-t border-slate-200 grid grid-cols-2 shrink-0">
          <button
            type="button"
            onClick={() => setActiveTab('beranda')}
            className={`flex flex-col items-center justify-center gap-0.5 text-xs font-medium ${
              activeTab === 'beranda' ? 'text-blue-600' : 'text-slate-500'
            }`}
          >
            <Smartphone className="w-4 h-4" />
            <span>Beranda</span>
          </button>
          <button
            type="button"
            onClick={() => setActiveTab('tentang')}
            className={`flex flex-col items-center justify-center gap-0.5 text-xs font-medium ${
              activeTab === 'tentang' ? 'text-blue-600' : 'text-slate-500'
            }`}
          >
            <Info className="w-4 h-4" />
            <span>Tentang</span>
          </button>
        </div>

        {/* Floating Battery Overlay Bubble */}
        {floatingBatteryOn && (
          <div
            onPointerDown={(e) => handlePointerDown('battery', e)}
            onPointerMove={handlePointerMove}
            onPointerUp={handlePointerUp}
            style={{
              left: `${batteryPos.x}px`,
              top: `${batteryPos.y}px`,
              opacity: batteryMinimized ? 0.45 : settings.opacity / 100,
              cursor: settings.draggable ? 'grab' : 'default',
            }}
            className={`absolute z-20 rounded-full border transition-opacity ${bubbleColorClass} ${
              batteryMinimized ? 'px-2 py-1 text-xs' : sizeStyle.pad
            }`}
            title={settings.draggable ? 'Geser bubble' : 'Posisi terkunci'}
          >
            {batteryMinimized ? (
              <span>●</span>
            ) : (
              <span className={`font-bold tabular-nums whitespace-nowrap ${sizeStyle.combo}`}>
                🎧 {primaryBattery}%
              </span>
            )}
          </div>
        )}

        {/* Floating Keyboard Overlay Popup */}
        {floatingKeyboardOn && (
          <div
            onPointerDown={(e) => handlePointerDown('keyboard', e)}
            onPointerMove={handlePointerMove}
            onPointerUp={handlePointerUp}
            style={{
              left: `${keyboardPos.x}px`,
              top: `${keyboardPos.y}px`,
              opacity: keyboardMinimized ? 0.45 : settings.opacity / 100,
              cursor: settings.draggable ? 'grab' : 'default',
            }}
            className={`absolute z-20 rounded-2xl border max-w-[205px] transition-opacity ${bubbleColorClass} ${
              keyboardMinimized ? 'px-2.5 py-1 text-xs' : sizeStyle.pad
            }`}
          >
            {keyboardMinimized ? (
              <span>⌨️</span>
            ) : (
              <div>
                <div className={`font-mono font-bold whitespace-nowrap ${sizeStyle.combo}`}>
                  {lastCombo}
                </div>
                <div className={`font-mono opacity-80 truncate ${sizeStyle.sub}`}>
                  {keyHistory || '...'}
                </div>
              </div>
            )}
          </div>
        )}

        {/* Bottom Sheet: Pengaturan Floating */}
        {settingsOpen && (
          <div className="absolute inset-0 z-30 bg-black/45 flex flex-col justify-end">
            <div className="bg-white rounded-t-3xl max-h-[82%] overflow-y-auto p-4 space-y-3.5">
              <div className="flex items-center justify-between">
                <span className="text-base font-bold text-slate-900">Pengaturan Floating</span>
                <button
                  type="button"
                  onClick={() => setSettingsOpen(false)}
                  className="text-xs font-semibold text-blue-600 px-2 py-1"
                >
                  Tutup
                </button>
              </div>

              {/* 1. Opacity */}
              <div>
                <div className="flex justify-between text-xs font-semibold text-slate-800 mb-1">
                  <span>Transparansi / Opacity</span>
                  <span className="text-blue-600 tabular-nums">{settings.opacity}%</span>
                </div>
                <input
                  type="range"
                  min={20}
                  max={100}
                  value={settings.opacity}
                  onChange={(e) =>
                    setSettings((s) => ({...s, opacity: Number(e.target.value)}))
                  }
                  className="w-full accent-blue-600"
                />
              </div>

              {/* 2. Size */}
              <div>
                <div className="text-xs font-semibold text-slate-800 mb-1.5">Ukuran Floating</div>
                <div className="grid grid-cols-3 gap-1.5">
                  {(['small', 'medium', 'large'] as const).map((sz) => (
                    <button
                      key={sz}
                      type="button"
                      onClick={() => setSettings((s) => ({...s, size: sz}))}
                      className={`py-1.5 text-xs font-medium rounded-lg border ${
                        settings.size === sz
                          ? 'bg-blue-600 text-white border-blue-600'
                          : 'bg-slate-50 text-slate-700 border-slate-200'
                      }`}
                    >
                      {sz === 'small' ? 'Kecil' : sz === 'medium' ? 'Sedang' : 'Besar'}
                    </button>
                  ))}
                </div>
              </div>

              {/* 3 & 4. Draggable + Lock */}
              <div className="flex items-center justify-between">
                <div>
                  <div className="text-xs font-semibold text-slate-800">Draggable</div>
                  {!settings.draggable && (
                    <div className="text-[10px] text-slate-500">
                      Posisi terkunci di koordinat terakhir
                    </div>
                  )}
                </div>
                <input
                  type="checkbox"
                  checked={settings.draggable}
                  onChange={(e) => setSettings((s) => ({...s, draggable: e.target.checked}))}
                  className="w-4 h-4 accent-blue-600"
                />
              </div>

              {/* 5. Auto-Hide */}
              <div>
                <div className="flex items-center justify-between">
                  <span className="text-xs font-semibold text-slate-800">Auto-Sembunyi</span>
                  <input
                    type="checkbox"
                    checked={settings.autoHide}
                    onChange={(e) => setSettings((s) => ({...s, autoHide: e.target.checked}))}
                    className="w-4 h-4 accent-blue-600"
                  />
                </div>
                {settings.autoHide && (
                  <div className="mt-1.5">
                    <div className="flex justify-between text-[11px] text-slate-500">
                      <span>Waktu tunggu</span>
                      <span className="tabular-nums">{settings.autoHideDelaySec} detik</span>
                    </div>
                    <input
                      type="range"
                      min={3}
                      max={10}
                      value={settings.autoHideDelaySec}
                      onChange={(e) =>
                        setSettings((s) => ({
                          ...s,
                          autoHideDelaySec: Number(e.target.value),
                        }))
                      }
                      className="w-full accent-blue-600"
                    />
                  </div>
                )}
              </div>

              {/* 6. Initial Position */}
              <div>
                <div className="text-xs font-semibold text-slate-800 mb-1.5">Posisi Awal</div>
                <div className="grid grid-cols-2 gap-1.5">
                  {(
                    [
                      ['top_left', 'Kiri Atas'],
                      ['top_right', 'Kanan Atas'],
                      ['bottom_left', 'Kiri Bawah'],
                      ['bottom_right', 'Kanan Bawah'],
                    ] as const
                  ).map(([val, label]) => (
                    <button
                      key={val}
                      type="button"
                      onClick={() => {
                        setSettings((s) => ({...s, initialPosition: val}));
                        applyInitialPosition(val);
                      }}
                      className={`py-1.5 text-xs font-medium rounded-lg border ${
                        settings.initialPosition === val
                          ? 'bg-blue-600 text-white border-blue-600'
                          : 'bg-slate-50 text-slate-700 border-slate-200'
                      }`}
                    >
                      {label}
                    </button>
                  ))}
                </div>
              </div>

              {/* 7. Lock Screen */}
              <div className="flex items-center justify-between">
                <span className="text-xs font-semibold text-slate-800">
                  Tampilkan di Lock Screen
                </span>
                <input
                  type="checkbox"
                  checked={settings.showOnLockScreen}
                  onChange={(e) =>
                    setSettings((s) => ({...s, showOnLockScreen: e.target.checked}))
                  }
                  className="w-4 h-4 accent-blue-600"
                />
              </div>

              {/* 8. Bg Color */}
              <div>
                <div className="text-xs font-semibold text-slate-800 mb-1.5">
                  Warna Background Floating
                </div>
                <div className="grid grid-cols-4 gap-1.5">
                  {(
                    [
                      ['black', 'Hitam'],
                      ['white', 'Putih'],
                      ['blue', 'Biru'],
                      ['transparent', 'Transp.'],
                    ] as const
                  ).map(([val, label]) => (
                    <button
                      key={val}
                      type="button"
                      onClick={() => setSettings((s) => ({...s, bgColor: val}))}
                      className={`py-1.5 text-[11px] font-medium rounded-lg border ${
                        settings.bgColor === val
                          ? 'bg-blue-600 text-white border-blue-600'
                          : 'bg-slate-50 text-slate-700 border-slate-200'
                      }`}
                    >
                      {label}
                    </button>
                  ))}
                </div>
              </div>

              {/* 9. Reset */}
              <button
                type="button"
                onClick={() => {
                  setSettings(DEFAULT_SETTINGS);
                  applyInitialPosition(DEFAULT_SETTINGS.initialPosition);
                }}
                className="w-full py-2 text-xs font-semibold text-rose-600 border border-rose-300 rounded-xl hover:bg-rose-50"
              >
                Reset ke Default
              </button>
            </div>
          </div>
        )}

        {/* Permission Popup Dialog Simulator */}
        {permDialogIdx !== null && (
          <div className="absolute inset-0 z-40 bg-black/50 flex items-center justify-center p-5">
            <div className="bg-white rounded-2xl p-4 w-full shadow-lg space-y-2.5">
              <div className="text-xs font-mono text-blue-600">
                Langkah {permDialogIdx + 1} / {PERMISSION_STEPS.length}
              </div>
              <div className="text-sm font-bold text-slate-900">
                {PERMISSION_STEPS[permDialogIdx].title}
              </div>
              <div className="text-[11px] font-mono text-slate-500 break-all">
                {PERMISSION_STEPS[permDialogIdx].perm}
              </div>
              <p className="text-xs text-slate-600 leading-relaxed">
                {PERMISSION_STEPS[permDialogIdx].desc}
              </p>
              {permNotice && (
                <div className="text-[11px] text-blue-700 bg-blue-50 border border-blue-200 rounded-lg p-2">
                  {permNotice}
                </div>
              )}
              <div className="flex justify-end gap-2 pt-1">
                <button
                  type="button"
                  onClick={() => {
                    setPermNotice(null);
                    if (permDialogIdx + 1 < PERMISSION_STEPS.length) {
                      setPermDialogIdx(permDialogIdx + 1);
                    } else {
                      setPermDialogIdx(null);
                    }
                  }}
                  className="px-3 py-1.5 text-xs font-medium text-slate-600 hover:bg-slate-100 rounded-lg"
                >
                  Nanti Saja
                </button>
                <button
                  type="button"
                  onClick={() =>
                    setPermNotice(
                      `Membuka ${PERMISSION_STEPS[permDialogIdx].target}`,
                    )
                  }
                  className="px-3 py-1.5 text-xs font-semibold bg-blue-600 text-white hover:bg-blue-700 rounded-lg"
                >
                  Buka Setting
                </button>
              </div>
            </div>
          </div>
        )}
      </div>
    </div>
  );
};
