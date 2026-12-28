# Architecture

<p align="center"><img src="assets/modules.svg" alt="The app's screens use the engine, which uses the Link runtime. Its packets go over Bluetooth LE or UDP to your device." width="900"></p>

The engine knows no Android and no service. Everything about a service comes from a [contract](contracts.md), so a new
service needs no new screen and no new test code.

## The engine

| Package | Its job |
| --- | --- |
| `contract` | Reads a descriptor set and the numbers of Link; decodes, encodes and checks messages |
| `wire` | Watches every packet that passes, reads it, and can lose, delay or repeat it for Break it |
| `log` | Turns packets into events, counts them, and writes recordings |
| `session` | One connection: opens it, keeps it open, makes calls |
| `tests` | Makes the end-to-end tests from a contract, runs them, sets values back |
| `health` | Turns the log into one verdict |

`WatchedTransport` sits between Link and the carrier. The app therefore sees the real packets, and nothing is added to
them. On a protected link the packets are sealed, so `WatchedCrypto` sits between Link and the crypto library as well: it
sees each packet before it is sealed and after it is opened. It passes keys on and does not look at them.

## The app

| Package | Its job |
| --- | --- |
| `model` | What the app holds while it runs: sessions, addresses, contracts, keys, recordings, the place of the person |
| `app` | The activity's content, the navigation bar, permissions, and what connects a screen to the model |
| `screens` | One file for each screen. A screen gets a value and actions, so a test can draw it without a device |
| `ui`, `theme` | Shared parts, icons, colours and type |

## Add a carrier

A carrier needs a `Transport` of Link and a connector, as `UdpConnector` in the engine and `BluetoothConnector` in
`bluetooth` have. Add it to `Carrier`, and let Discover find or accept its targets.

## The copied runtime

`runtime/sources` is copied from runtime-kotlin, at the commit in [`runtime/COMMIT`](../runtime/COMMIT). Change the code
there, never here, and then copy it again:

```sh
tools/sync-runtime.sh PATH_TO_RUNTIME_KOTLIN COMMIT
```

## Tests

| Where | What it checks |
| --- | --- |
| `engine/src/test` | Contracts, health, the log, and sessions against a real Link peer |
| `ScreensTest`, `MainBarTest` | What the screens and the bar do when a person uses them |
| `ScreenshotTest` and the other `ShotsTest`s | Draw every screen, light and dark, and the pictures of these pages. Look at the pictures: they compare nothing by themselves |
| `LinkKeysTest` | How keys are kept, with a keystore in memory |
| `AppTest`, `ProtectedAppTest` | The whole app against a thermometer over UDP on the same computer, without and with a key |

No test covers Bluetooth.

## Diagrams

Edit the `.diagram.ts` file in `docs/assets`, then write the SVG again with Node 22.18 or newer:

```sh
node docs/assets/kit/render.ts docs/assets
```
