#!/usr/bin/env python3
"""OpenWatch BLE probe for HryFine-compatible watches.

Safe by design: only documented read/query commands and the find-watch vibration.
It never sends reset, factory-test, binding or OTA commands.

Usage:
    python3 tools/hry_probe.py --name "Watch 10"
    python3 tools/hry_probe.py --address 41:42:C6:40:F0:21
    python3 tools/hry_probe.py --list

Requires: bleak >= 0.22 (pip install -r tools/requirements.txt)
"""
from __future__ import annotations

import argparse
import asyncio
import datetime
import sys
from dataclasses import dataclass

from bleak import BleakClient, BleakScanner
from bleak.backends.device import BLEDevice

NUS_SERVICE = "6e400001-b5a3-f393-e0a9-e50e24dcca9f"
NUS_RX = "6e400002-b5a3-f393-e0a9-e50e24dcca9f"
NUS_TX = "6e400003-b5a3-f393-e0a9-e50e24dcca9f"
BATTERY = "00002a19-0000-1000-8000-00805f9b34fb"
DEVICE_INFO = {
    "00002a29-0000-1000-8000-00805f9b34fb": "manufacturer",
    "00002a24-0000-1000-8000-00805f9b34fb": "model",
    "00002a25-0000-1000-8000-00805f9b34fb": "serial",
    "00002a26-0000-1000-8000-00805f9b34fb": "firmware",
    "00002a27-0000-1000-8000-00805f9b34fb": "hardware",
}

FEATURES = [
    # (byte, mask, inverted, name)
    (1, 0x80, False, "isBLE3"),
    (1, 0x40, False, "contacts"),
    (1, 0x10, False, "temperature"),
    (1, 0x08, False, "hourFormatSwitch"),
    (1, 0x04, False, "unitSwitch"),
    (1, 0x02, False, "language"),
    (1, 0x01, False, "bloodOxygen"),
    (2, 0x80, False, "watchFaceSet"),
    (2, 0x40, False, "watchFaceCustom"),
    (2, 0x20, False, "watchFacePush"),
    (2, 0x10, True, "choosePaper"),
    (14, 0x20, False, "pushCall"),
    (14, 0x10, False, "sos"),
    (15, 0x80, True, "raiseWake"),
    (15, 0x40, False, "pair"),
    (15, 0x20, False, "deviceInfo"),
    (15, 0x04, False, "drinkWater"),
    (15, 0x02, False, "newMsgSettings"),
    (16, 0x40, False, "ota"),
    (18, 0x08, False, "weather7day"),
    (18, 0x04, False, "userName"),
    (19, 0x80, False, "sedentary"),
    (23, 0x40, True, "sleepUi"),
]


def frame(command: int, key: int, payload: bytes = b"", version: int = 1) -> bytes:
    body = bytes(
        [
            0xDF,
            ((len(payload) + 5) >> 8) & 0xFF,
            (len(payload) + 5) & 0xFF,
            0,
            command & 0xFF,
            version & 0xFF,
            key & 0xFF,
            (len(payload) >> 8) & 0xFF,
            len(payload) & 0xFF,
        ]
    ) + payload
    checksum = sum(body) & 0xFF
    return body[:3] + bytes([checksum]) + body[3:]


def time_payload(now: datetime.datetime) -> bytes:
    year = now.year - 2000
    return bytes(
        [
            ((year << 2) + (now.month >> 2)) & 0xFF,
            (((now.month & 3) << 6) + (now.day << 1) + (now.hour >> 4)) & 0xFF,
            (((now.hour & 15) << 4) + (now.minute >> 2)) & 0xFF,
            (((now.minute & 3) << 6) + now.second) & 0xFF,
        ]
    )


class Assembler:
    def __init__(self) -> None:
        self.buffer = b""

    def feed(self, data: bytes) -> list[bytes]:
        self.buffer += data
        frames: list[bytes] = []
        while self.buffer:
            positions = [p for p in (self.buffer.find(b"\xdf"), self.buffer.find(b"\xfd")) if p >= 0]
            if not positions:
                self.buffer = b""
                break
            start = min(positions)
            if start:
                self.buffer = self.buffer[start:]
            if len(self.buffer) < 4:
                break
            total = int.from_bytes(self.buffer[1:3], "big") + 4
            if total < 9 or total > 1024:
                self.buffer = self.buffer[1:]
                continue
            if len(self.buffer) < total:
                break
            candidate, self.buffer = self.buffer[:total], self.buffer[total:]
            if (sum(candidate) - candidate[3]) & 0xFF != candidate[3]:
                print(f"  BAD CHECKSUM {candidate.hex(' ')}")
                continue
            frames.append(candidate)
        return frames


def describe(raw: bytes) -> None:
    if raw[0] == 0xFD:
        print(
            f"  ACK cmd=0x{raw[4]:02X} key=0x{raw[5]:02X} aux=0x{int.from_bytes(raw[6:8], 'big'):04X} status={raw[8]}"
        )
        return
    command = raw[4]
    version = raw[5]
    key = raw[6]
    payload = raw[9:]
    print(f"  DF cmd=0x{command:02X} ver=0x{version:02X} key=0x{key:02X} payload={payload.hex(' ')}")
    if command == 0x19 and len(payload) >= 27:
        block = payload[:27]
        enabled = [
            name
            for index, mask, inverted, name in FEATURES
            if ((block[index] & mask) != 0) != inverted
        ]
        print(f"    features: {', '.join(enabled)}")
    elif command == 0xF3 and len(payload) >= 3:
        offset = 0
        version_len = payload[offset]
        offset += 1
        firmware = payload[offset : offset + version_len].decode("utf-8", "replace")
        offset += version_len
        project = ""
        if offset < len(payload):
            project_len = payload[offset]
            offset += 1
            project = payload[offset : offset + project_len].decode("utf-8", "replace")
        print(f"    firmware={firmware!r} project={project!r}")
    elif command == 0x0F and len(payload) >= 57 and key == 0x09:
        count = payload[0]
        active = payload[1:9].hex().upper()
        codes = [payload[9 + i * 8 : 17 + i * 8].hex().upper() for i in range(5)]
        print(f"    faces={count} active={active} codes={codes}")
        print(
            f"    background_limit={int.from_bytes(payload[49:53], 'big')} face_limit={int.from_bytes(payload[53:57], 'big')}"
        )


async def list_devices(timeout: float = 12.0) -> list[tuple[BLEDevice, object]]:
    print(f"Scanning for {timeout:.0f}s ...", flush=True)
    found = await BleakScanner.discover(timeout=timeout, return_adv=True)
    result = []
    for device, adv in found.values():
        name = device.name or adv.local_name
        if not name:
            continue
        print(
            f"  {device.address}  rssi={adv.rssi:>4}  name={name!r}  uuids={adv.service_uuids}  "
            f"manufacturer={ {k: v.hex() for k, v in adv.manufacturer_data.items()} }"
        )
        result.append((device, adv))
    result.sort(key=lambda item: item[1].rssi, reverse=True)
    return result


async def probe(device: BLEDevice, vibrate: bool, retries: int = 1, connect_timeout: float = 25.0) -> int:
    print(f"Connecting to {device.address} ({device.name}) ...", flush=True)
    assembler = Assembler()

    def on_notify(_characteristic, data: bytearray) -> None:
        print(f"  RX {bytes(data).hex(' ')}")
        for raw in assembler.feed(bytes(data)):
            describe(raw)

    client = None
    for attempt in range(1, retries + 1):
        target = device
        if retries > 1:
            print(f"  scan before attempt {attempt}/{retries} ...", flush=True)
            found = await BleakScanner.discover(timeout=3, return_adv=True)
            target = next(
                (
                    candidate
                    for candidate, _adv in found.values()
                    if candidate.address.lower() == device.address.lower()
                ),
                None,
            )
            if target is None:
                print("  not advertising right now")
                await asyncio.sleep(0.5)
                continue
        try:
            candidate = BleakClient(target, timeout=connect_timeout)
            await candidate.connect()
            client = candidate
            print(f"Connected on attempt {attempt}/{retries}.")
            break
        except Exception as error:  # noqa: BLE001
            print(f"  attempt {attempt}/{retries} failed: {type(error).__name__} {error}")
            await asyncio.sleep(1.0)

    if client is None:
        print("CONNECT FAILED after all attempts.")
        print(
            "Hint: these watches often switch Bluetooth off when not connected. "
            "Wake the screen and keep tapping it while the probe reconnects, "
            "or put the watch into its Bluetooth/pairing menu."
        )
        return 2

    try:
        print("Connected.")
        print("GATT services:")
        for service in client.services:
            print(f"  SVC {service.uuid} {service.description}")
            for characteristic in service.characteristics:
                print(
                    f"    CH {characteristic.uuid} props={','.join(characteristic.properties)} handle={characteristic.handle}"
                )
                for descriptor in characteristic.descriptors:
                    print(f"      DESC {descriptor.uuid}")

        for uuid, label in [(BATTERY, "battery"), *DEVICE_INFO.items()]:
            try:
                value = await client.read_gatt_char(uuid)
                if label == "battery" and value:
                    print(f"  READ battery = {value[0]}%")
                else:
                    print(f"  READ {label} = {value.decode('utf-8', 'replace').strip()!r}")
            except Exception as error:  # noqa: BLE001
                print(f"  READ {label} failed: {error}")

        try:
            await client.start_notify(NUS_TX, on_notify)
            print("Subscribed to notifications.")
        except Exception as error:  # noqa: BLE001
            print(f"Notify setup failed: {error}")
            return 3

        commands = [
            ("time sync", frame(0x02, 0x01, time_payload(datetime.datetime.now()))),
            ("features", frame(0x19, 0x00)),
            ("device info", frame(0xF3, 0x00)),
            ("watch faces", frame(0x0F, 0x01)),
        ]
        for label, payload in commands:
            print(f"TX {label}: {payload.hex(' ')}")
            await client.write_gatt_char(NUS_RX, payload, response=False)
            await asyncio.sleep(1.5)

        if vibrate:
            print("TX find watch (vibration starts)")
            await client.write_gatt_char(NUS_RX, frame(0x02, 0x0B, b"\x01"), response=False)
            await asyncio.sleep(1.5)
            print("TX find watch (stop)")
            await client.write_gatt_char(NUS_RX, frame(0x02, 0x0B, b"\x00"), response=False)
            await asyncio.sleep(1.0)
    finally:
        await client.disconnect()
    return 0


async def main() -> int:
    parser = argparse.ArgumentParser(description="OpenWatch safe BLE probe")
    parser.add_argument("--name", help="substring of the advertised name")
    parser.add_argument("--address", help="BLE address")
    parser.add_argument("--list", action="store_true", help="only list devices")
    parser.add_argument("--no-vibrate", action="store_true", help="skip the find-watch command")
    parser.add_argument("--retries", type=int, default=1, help="connection attempts (default 1)")
    parser.add_argument(
        "--connect-timeout",
        type=float,
        default=25.0,
        help="seconds per connection attempt (default 25)",
    )
    args = parser.parse_args()

    devices = await list_devices()
    if args.list:
        return 0
    if not devices:
        print("No named BLE devices found.")
        return 1

    selected = None
    if args.address:
        selected = next((d for d, _ in devices if d.address.lower() == args.address.lower()), None)
    elif args.name:
        needle = args.name.lower()
        selected = next((d for d, _ in devices if needle in (d.name or "").lower()), None)
    else:
        likely = [d for d, _ in devices if any(word in (d.name or "").lower() for word in ("watch", "hry", "fit", "band"))]
        selected = likely[0] if likely else None
        if selected is None:
            print("Pass --name or --address to choose a device.")
            return 1

    if selected is None:
        print("Target not found. Keep the watch awake and not connected to a phone.")
        return 1
    return await probe(
        selected,
        vibrate=not args.no_vibrate,
        retries=max(1, args.retries),
        connect_timeout=max(2.0, args.connect_timeout),
    )


if __name__ == "__main__":
    sys.exit(asyncio.run(main()))
