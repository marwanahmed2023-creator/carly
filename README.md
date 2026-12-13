# Carly — BLE Robot Controller

A lightweight installable web app for the Arduino Nano + HM-10 BLE car.

## Controls
- Hold **F / B / L / R**: sends that direction while pressed.
- Release: sends **S** immediately so the motors coast.
- **Emergency Stop**: sends **B** for 1 second, then **S**.
- Speed slider and +/- buttons: send the existing `+` / `-` commands in 15-point steps.

## BLE compatibility
- UART service: `FFE0`
- UART characteristic: `FFE1`
- Default HM-10 UART baud rate is configured on the Arduino side (the app writes BLE GATT values).
- Uses Web Bluetooth. Open the hosted site in Chrome on Android over HTTPS. Bluetooth permissions are requested when you tap Connect.

## Publish free with GitHub Pages
In the repository: **Settings → Pages → Deploy from a branch → main → /(root) → Save**.
After deployment, open the Pages URL in Chrome on Android. No paid hosting or backend is required.

## Firmware protocol
The car firmware must accept `F`, `B`, `L`, `R`, `S`, `+`, and `-`.
