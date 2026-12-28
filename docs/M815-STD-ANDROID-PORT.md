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

## Required real-device evidence before protocol implementation

Ask the owner to connect the M815-STD to the S10 Plus through the same DeX hub and provide:
1. App diagnostic screen showing VID/PID and all USB interface/endpoint descriptors, first using the 2.4 GHz receiver.
2. The same diagnostic in wired USB-C mode.
3. Whether the mouse pointer continues moving in DeX while diagnostics run.
4. Exact M815-STD physical label/revision if available.

If possible, collect a read-only HID report descriptor and safe GET_REPORT responses. Do not send SET_REPORT/SET_FEATURE until the protocol is established.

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
