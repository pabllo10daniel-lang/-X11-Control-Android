# Redragon Neva Standard M815-STD — Android/DeX port plan

## Goal

Add support for the Redragon Neva Standard **M815-STD** to the existing Android configurator while preserving the stable Attack Shark X11 0.2.31 implementation unchanged.

The target environment is Android phones, especially Galaxy S10 Plus running Samsung DeX through a USB-C hub connected to a monitor. The mouse must remain usable as a pointer while the app performs safe, short configuration transactions.

## Confirmed manufacturer specifications

Source: Redragon Brazil product page:
https://www.redragon.com.br/produtos/mouses/neva-standard-edition/

- Exact SKU: M815-STD (Neva Standard Edition; do not confuse with M815 or M815-PRO)
- Sensor: PixArt PAW3311
- DPI: up to 12,000
- Polling rate: up to 1,000 Hz
- Six programmable buttons
- Wired USB-C, 2.4 GHz receiver, and Bluetooth
- No lighting/RGB
- 400 mAh battery

Official product/software pages:
- https://novo.redragon.com.br/produto/neva-standard
- https://www.redragon.com.br/downloads/softwares/
- Official Windows package listed as “M815-STD - Software.exe” (02/10/2025):
  https://solidpower.cloudstorage.pw/REDRAGON/SOFTWARES/M815-STD%20-%20Software.exe

## Existing code to reuse

The current stable branch contains reusable Android USB/HID infrastructure and Compose UI patterns:
- USB device enumeration and permission flow
- Interface/endpoint descriptor inspection
- Feature-report transfer helpers and diagnostic reporting
- Background execution for USB operations to avoid blocking the UI
- DPI, polling-rate and button-configuration UI patterns
- Unit-test setup for report builders

The existing X11 protocol builders, model IDs, report IDs, checksums, ACK rules, and battery event parser are **X11-specific**. They must not be reused for the Redragon unless independent evidence proves a shared protocol. In particular, do not send X11 SET_FEATURE reports to an unidentified device.

## Architecture direction

Introduce a separate device profile/protocol boundary, keeping X11 as-is:
- Device discovery identifies a supported model by observed USB VID/PID and HID descriptors, not by marketing name alone.
- M815-STD protocol implementation is separate from X11Protocol.
- Read-only inspection is implemented before any write operation.
- Writes are gated behind positive model/protocol identification and use report lengths, IDs, checksums, and ACK behavior confirmed from the official M815-STD package or controlled device captures.
- Do not claim support for Bluetooth until separately verified; begin with wired USB-C and 2.4 GHz receiver.
- Hide unsupported settings (e.g. RGB) rather than showing nonfunctional controls.

## Samsung DeX and hub requirements

The app must:
- Work on Galaxy S10 Plus / Android 12 in DeX with HDMI monitor and USB-C hub.
- Keep the mouse pointer functional; avoid unnecessarily claiming/detaching the OS HID interface.
- Use short, bounded USB control transfers on a worker thread.
- Handle permission prompts and reconnects without requiring the app to be relaunched.
- Log VID, PID, device name, interface IDs/classes/subclasses/protocols, endpoint direction/type/max packet size, and transfer return values.
- Distinguish wired, 2.4 GHz receiver, and Bluetooth paths in diagnostics where Android exposes that information.

## Built-in diagnostics (do not depend on a third-party USB info app)

The owner previously tried a generic USB information app and found it unhelpful. Therefore, the development APK should include its own model-neutral USB diagnostic screen. It must enumerate every attached USB device regardless of VID/PID and show:
- VID/PID in hexadecimal, device name, manufacturer/product strings when Android exposes them.
- Every interface: ID, class, subclass, protocol, and endpoint count.
- Every endpoint: address, direction, transfer type, max packet size, and interval.
- Permission/open status and exact return/error values from any explicitly requested read-only probe.
- A copyable/exportable diagnostic report.

The diagnostic screen must not claim HID interfaces, detach drivers, poll interrupt-IN endpoints, or send SET_REPORT/SET_FEATURE by default. Initial enumeration should be passive so the pointer remains usable in DeX. Any optional active read probe must be clearly separated, time-bounded, and require explicit user action.

## Required real-device evidence before protocol implementation

Use the app's own diagnostic screen on the friend's S10 Plus and DeX hub:
1. Capture the 2.4 GHz receiver mode.
2. Capture wired USB-C mode.
3. Confirm whether the pointer continues moving while passive diagnostics are displayed.
4. Record the exact M815-STD physical label/revision if available.

If possible, collect a read-only HID report descriptor and safe GET_REPORT responses only after passive enumeration. Do not send SET_REPORT/SET_FEATURE until the protocol is established.

## Milestones

1. Add model-neutral device diagnostics and a model profile registry without changing X11 behavior.
2. Collect M815-STD descriptors and compare wired vs receiver mode.
3. Inspect official Windows package metadata/resources and determine its HID transport/protocol.
4. Implement read-only M815-STD identification and tests.
5. Implement one low-risk setting at a time (DPI first), with ACK/read-back verification.
6. Validate on the friend's M815-STD in DeX, then add polling and button mapping if supported.
7. Build a separate test APK; keep stable X11 0.2.31 untouched.

## Current status

Research and port plan only. No M815-STD protocol has yet been confirmed, and no write commands have been sent to the device.


## New hardware evidence (2026-12-27)

### Wired M815-STD capture supplied by the owner

The passive Android USB report for the friend's mouse connected by USB-C showed:

- VID:PID: `3554:F55E`
- Manufacturer string: `Compx`
- Product string: `3-Mode Mouse`
- Three HID interfaces:
  - Interface 0: HID boot keyboard protocol, one 8-byte interrupt-IN endpoint.
  - Interface 1: HID, one 17-byte interrupt-IN endpoint.
  - Interface 2: HID mouse protocol, one 7-byte interrupt-IN endpoint.
- No interrupt-OUT endpoint was exposed in the descriptor report.

This is a real observation from the M815-STD test device, but does not identify the configuration protocol by itself. HID feature/control transfers may exist even when no interrupt-OUT endpoint is listed.

### Candidate 2.4 GHz receiver ID — not yet confirmed on M815-STD

Independent public Linux USB enumeration logs identify `3554:F55D` as a Compx 2.4 GHz wireless receiver, while `3554:F55E` is listed as a Compx 3-mode wired mouse:
- https://paste.cachyos.org/p/c8c1279
- https://githubhelp.com/Qehbr/m913-ctl/issues/4

A separate public WebHID project documents the same pair for Redragon G49 / M916 Pro 1K hardware using PAW3311 / PAW3395 families:
- https://github.com/dongkid/g49-web-control

This makes `3554:F55D` a strong candidate to look for in the M815-STD receiver mode, but it is **not confirmed for M815-STD**. Similar sensor or vendor IDs do not prove identical board identity or configuration protocol. Do not enable writes based on this candidate alone.

### 2.4 GHz capture behavior

The owner reports that the pointer worked through the 2.4 GHz receiver, but the first diagnostic report showed zero devices in Android `UsbManager.deviceList`. The exact cause is unresolved. Do not assume that the receiver is absent or that the app has a generic enumeration bug without additional evidence.

The passive diagnostic now also enumerates Android `InputDevice` entries (ID, name, descriptor, VID/PID, sources, external flag, keyboard type) separately from `UsbManager`. This will distinguish:
- USB device visible to both APIs;
- system input device visible while absent from `UsbManager`;
- neither API exposing the mouse.

This additional enumeration does not open or claim USB interfaces and does not send commands. It is intended to preserve normal pointer behavior in DeX.
