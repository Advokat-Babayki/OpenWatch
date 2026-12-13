# OpenWatch BLE probe

The probe is a read-only research tool for HryFine-compatible watches. It scans BLE devices,
dumps GATT services, reads standard battery and device-information characteristics, then sends
only documented safe frames: time sync, feature query, device-info query, watch-face query and
an optional find-watch vibration.

It never sends reset, binding, factory-test, OTA or firmware commands.

## Setup

```bash
python3 -m venv .venv
.venv/bin/pip install -r tools/requirements.txt
```

## Usage

```bash
# See what is in the air
.venv/bin/python tools/hry_probe.py --list

# Probe the watch (make sure it is not connected to a phone)
.venv/bin/python tools/hry_probe.py --name "Watch 10"
.venv/bin/python tools/hry_probe.py --address XX:XX:XX:XX:XX:XX --no-vibrate
```

If the connection fails while the watch is paired with a phone, disable Bluetooth on that
phone, close HryFine, wake the watch and retry. Most cheap watches accept only one active
connection.

The output uses the same frame layout as `protocol/` so captures can be compared with the
automated tests.
