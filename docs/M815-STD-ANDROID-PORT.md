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

### Confirmed 2.4 GHz receiver identity from Android InputDevice

A later passive diagnostic capture on the friend's Galaxy S10 Plus / DeX, with the M815-STD connected through its 2.4 GHz receiver, returned zero entries from `UsbManager.deviceList` but exposed two external Android input devices:

- Name: `CX 2.4G Wireless Receiver`
- VID:PID: `3554:F5D5`
- Android InputDevice IDs: `94` and `95`
- Both entries report `external=true`; one exposes sources `0x00000101`, the other `0x01002313`.

This is direct evidence that the Android input subsystem recognizes the M815-STD 2.4 GHz receiver as `3554:F5D5`, even though `UsbManager` does not list it in this capture. The two InputDevice entries are separate logical input devices associated with the same receiver, not evidence of two physical receivers. The earlier `3554:F55D` candidate came from unrelated Compx/Redragon references and is not the ID observed on this M815-STD; do not use it as the receiver identity.

This capture confirms receiver enumeration through Android's input subsystem, but does not reveal the receiver's USB interfaces, HID report descriptor, feature-report transport, or configuration protocol. It does not authorize any write commands. Keep all M815-STD diagnostics passive until the protocol is independently established.

### 2.4 GHz capture behavior

The owner reports that the pointer worked through the 2.4 GHz receiver, but the first diagnostic report showed zero devices in Android `UsbManager.deviceList`. The exact cause is unresolved. Do not assume that the receiver is absent or that the app has a generic enumeration bug without additional evidence.

The passive diagnostic now also enumerates Android `InputDevice` entries (ID, name, descriptor, VID/PID, sources, external flag, keyboard type) separately from `UsbManager`. This will distinguish:
- USB device visible to both APIs;
- system input device visible while absent from `UsbManager`;
- neither API exposing the mouse.

This additional enumeration does not open or claim USB interfaces and does not send commands. It is intended to preserve normal pointer behavior in DeX.


### Interpretation of 2.4 GHz InputDevice capture (2026-12-27)

The `UsbManager`/`InputDevice` discrepancy is now narrowed: Android's input subsystem can expose the receiver as external input devices while the app's `UsbManager.deviceList` remains empty. This is not sufficient to conclude that the receiver is Bluetooth, missing, or defective. It is also not sufficient to perform HID control transfers because the passive report contains no USB interface/endpoint descriptors for the receiver. The next engineering step is to investigate safe Android-side discovery/descriptor access for this exact receiver path, without claiming interfaces or interrupting DeX pointer operation. No further user-side third-party USB-info app is required.


## Protocol lead from a closely matching Compx platform (2026-12-27)

A public reverse-engineering report for the Redragon M917 GB Pro documents the same OEM IDs observed on this M815-STD test unit:

- Wired: `3554:F55E`
- 2.4 GHz receiver: `3554:F5D5`, product string `CX 2.4G Wireless Receiver`

Reference: https://github.com/libratbag/libratbag/issues/1854

That report describes a configuration HID collection on interface 1 / usage page `0xFF04`, with:
- Feature report ID `0x06`, 7 data bytes, used for state reading.
- Report ID `0x08`, 16 data bytes, used for configuration commands.
- A 17-byte interrupt-IN notification on endpoint `0x82` for DPI button events.

This is especially interesting because the M815-STD wired capture supplied by the owner also has three HID interfaces, with interface 1 exposing endpoint `0x82` (17-byte interrupt-IN) and interface 2 exposing endpoint `0x83` (7-byte interrupt-IN). The M815-STD's observed VID/PID pair and endpoint topology therefore match this Compx platform reference unusually closely.

**Important limit:** the public report is for an M917 GB Pro, not the M815-STD. Shared OEM IDs and matching endpoint sizes are strong evidence of a related hardware/protocol family, but do not prove identical report descriptors, command semantics, checksums, firmware behavior, or safe write sequences. The M815-STD has no RGB according to Redragon's official product specifications, so M917 lighting commands must not be exposed for this model.

### Next safe engineering step

On the wired M815-STD path (where Android UsbManager did enumerate the device), add an explicitly requested, read-only HID report-descriptor fetch using the standard USB GET_DESCRIPTOR request for the HID report descriptor, first targeting interface 1. This request must:
- require the normal Android USB permission;
- use a bounded timeout and a bounded descriptor buffer;
- not claim or detach any interface;
- not poll interrupt endpoints;
- not send SET_REPORT, SET_FEATURE, or any vendor-specific OUT transfer;
- log the raw descriptor bytes and parsed usage pages/report IDs;
- fail closed if the interface/descriptor cannot be read.

The 2.4 GHz receiver currently appears only through Android InputDevice on the friend's Samsung DeX capture, not UsbManager. Do not attempt a control transfer to it until Android exposes a USB device handle. The passive app now labels the exact observed external receiver VID/PID `3554:F5D5`; it still sends no commands.

The next user test should therefore be a read-only descriptor capture in **wired USB-C mode**, not another generic USB-info app and not another 2.4 GHz enumeration attempt. Only after comparing the M815-STD descriptor with the M917 reference should we implement a read-only Feature Report `0x06` probe. No writes are authorized at this stage.
