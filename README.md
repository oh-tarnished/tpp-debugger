<p align="center"><img src="docs/assets/logo.svg" alt="The Protobuf Project" width="140"></p>

<h1 align="center">Protobuf Debugger</h1>

<p align="center">An Android app that shows what a device says, message by message,<br>and tests the device against its own contract.</p>

> **Status: draft, version 0.1.8.** It works in tests on a computer, against a real Link peer over UDP on the same
> machine and over a pretend USB cable. **The app has not yet been used on a phone with a device.** Its Bluetooth part is
> compiled and checked by lint only.

It is one debugger for every repository of [The Protobuf Project](https://github.com/the-protobuf-project). Today it
speaks [Link](https://github.com/the-protobuf-project/link), the project's message link between a device and anything
else. gRPC and MCP are listed in the app as not available yet.

<table align="center">
  <tr>
    <td align="center"><img src="docs/assets/screens/health.png" alt="Health: no problems found, messages per second, and the counts" width="180"></td>
    <td align="center"><img src="docs/assets/screens/traffic.png" alt="Traffic: every message, newest first, with its value" width="180"></td>
    <td align="center"><img src="docs/assets/screens/message.png" alt="One message: its bytes, its fields and how it travelled" width="180"></td>
    <td align="center"><img src="docs/assets/screens/tests.png" alt="End-to-end tests made from the contract" width="180"></td>
  </tr>
  <tr>
    <td align="center"><b>Health</b></td>
    <td align="center"><b>Traffic</b></td>
    <td align="center"><b>One message</b></td>
    <td align="center"><b>End-to-end tests</b></td>
  </tr>
</table>

The pictures come from the real screens, drawn by the tests with example data.

## What it does

| Place | What you can do there |
| --- | --- |
| **Health** | See in one line whether the connection is fine, and what is wrong when it is not. |
| **Traffic** | Read, search and filter every message. Pause the list, mark a moment, share a recording. |
| **Calls** | Call the device with a form made from the contract. It warns before you send a value outside a rule. |
| **Tools** | Run end-to-end tests made from the contract, make trouble on purpose, update the firmware, or protect the link with a key. |
| **Targets** | Find devices over Bluetooth and on a USB cable, add network addresses, add your own contract, open old recordings. |

The [guide](docs/guide.md) goes through every screen.

## Install

There is no store release and no signed build. Build the APK as below, connect a phone with USB debugging on, then:

```sh
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

The phone needs Android 12 for network addresses and USB, and Android 13 for Bluetooth.

## Build and test

You need JDK 21 and the Android SDK with platform 37. Put their paths in `JAVA_HOME` and `ANDROID_HOME`. The Gradle
wrapper gets everything else.

```sh
./gradlew :app:assembleDebug
./gradlew :engine:test :app:testDebugUnitTest :app:lintDebug
```

193 tests pass. They run on the computer: no phone or emulator is needed. One more updates the C device of runtime-cpp; it
is skipped unless `TPP_UPDATES_DEVICE` and `TPP_UPDATES_SIGN` name its programs. One test starts the whole app, connects it to a
thermometer over UDP on the same machine, and runs the end-to-end tests of the contract.

This draws every screen again: the whole screens into [`screenshots`](screenshots), light and dark, and the pictures of
this documentation into `docs/assets/screens`:

```sh
./gradlew :app:testDebugUnitTest -Proborazzi.test.record=true
```

## How it is built

<p align="center"><img src="docs/assets/modules.svg" alt="The app's screens use the engine, which uses the Link runtime. Its packets go over Bluetooth LE, UDP or USB to your device." width="900"></p>

| Path | What it is |
| --- | --- |
| [`app`](app) | The screens, in Jetpack Compose with Material 3 Expressive. |
| [`engine`](engine) | Contracts, packet reading, the event log, sessions, tests. Plain Kotlin, no Android. |
| [`bluetooth`](bluetooth) | Finds devices and connects to them over Bluetooth LE. |
| [`usb`](usb) | Finds boards on a USB cable and opens their serial ports. |
| [`link`](link) | Compiles the Link runtime from `runtime/sources`. |
| [`updates`](updates) | Compiles the host of firmware updates from `runtime/sources`, and a pretend board for the tests. |
| [`runtime`](runtime) | A copy of [runtime-kotlin](https://github.com/the-protobuf-project/runtime-kotlin) at one fixed commit. Do not edit it. |
| [`tools`](tools) | Scripts that refresh the runtime and the built-in contract. |
| [`screenshots`](screenshots) | Every screen, drawn by the tests. |

## Documentation

| Page | Read it to |
| --- | --- |
| [Guide](docs/guide.md) | Use the app, screen by screen |
| [Contracts](docs/contracts.md) | Teach the app your own service |
| [USB cable](docs/usb.md) | Debug a board that is plugged into the phone |
| [Encryption](docs/encryption.md) | Protect a link with a key |
| [Firmware update](docs/firmware.md) | Put a new version on a board |
| [Saving from the board](docs/saving.md) | See why it is missing and what it needs |
| [Recordings](docs/recordings.md) | Read a shared recording with another program |
| [Architecture](docs/architecture.md) | Change the code |

## What is missing

| Part | State |
| --- | --- |
| UDP | Works in tests against a real Link peer |
| Bluetooth LE | Written and compiled, not tried on a phone |
| USB cable | Works in tests with a pretend cable. **Never run on a phone or with a real board.** Only boards with a standard serial port (CDC ACM) |
| Your own contract, from files | Works in tests. Android's file picker itself has not been tried on a phone |
| Encryption | Works in tests on a computer. Not tried with the Keystore of a phone, and **nobody independent has reviewed the design** |
| Firmware update | Works in tests on a computer, power cuts included. **Never run on a real board.** Only for a link that carries the updates service alone |
| Saving from the board | Not available yet: Link has no service for it. [What is needed](docs/saving.md) |
| gRPC, MCP | Not available yet |
| A timeline for each call | Planned |

## Privacy

Addresses, contracts and recordings stay on the phone, and the app keeps them out of Android's backup. A recording leaves the
phone only when you share it. A link is **not encrypted** until you give the
app a [key](docs/encryption.md) for the target, and that encryption has had no independent review.

## License

[Apache License 2.0](LICENSE). The icons are Google's Material icons; see [NOTICE](NOTICE).
