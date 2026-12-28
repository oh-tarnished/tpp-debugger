# Firmware update

The app can send a new firmware image to a board, let the board try it, and keep it or go back. It uses the
[updates service of Link](https://github.com/the-protobuf-project/link/tree/main/docs/updates).

> **This has never run on a real board.** It was tested on a computer: with a pretend board in Kotlin, and with the C core
> of runtime-cpp over a file that stands for the flash. Have a cable ready that can write the old firmware again.

<table align="center">
  <tr>
    <td align="center"><img src="assets/screens/firmware.png" alt="Firmware update: what runs now, and the two files of the new version" width="260"></td>
    <td align="center"><img src="assets/screens/firmware-sending.png" alt="Firmware update: 206 of 486 KB are on the board" width="260"></td>
    <td align="center"><img src="assets/screens/firmware-trial.png" alt="Firmware update: the new version runs on trial" width="260"></td>
  </tr>
  <tr>
    <td align="center">Choose the two files</td>
    <td align="center">Sending</td>
    <td align="center">On trial</td>
  </tr>
</table>

## What the board needs

The board must speak the contract **Updates** (`tpp.updates.v1.Updates`, built into the app) and no other on this link.
The generated code of the updates service refuses a link that also carries another service, so for any other contract
the tool says that it cannot be used.

## Update a board

1. Connect to the board and choose the contract **Updates**.
2. Open **Tools**, then **Firmware update**. The screen shows what runs now.
3. Choose the **image** and its **signed manifest**. The app checks that the two belong together.
4. **Send to the board.** The old version goes on running.
5. **Install.** The app asks first, because the board restarts.
6. The new version runs **on trial**. **Keep it** when the board does what it should, or **Go back**. When the board restarts
   before you keep it, the old version runs again.

The app never installs, keeps or goes back without asking you.

## When something stops it

| It stopped because | What happens |
| --- | --- |
| The connection or the power was cut | The app waits a minute for the board, then goes on where the board is. |
| It took longer, or you closed the app | Connect again and choose the same two files. **Send the rest** goes on where the board is. |
| You want another image | **Cancel this update** first. The board forgets what it has. |
| The new version crashes | The board starts the old one, and the screen says why. |

The app asks the board for everything that it shows, also for the list of earlier updates. It keeps the two files in
memory only.

## The two files

`updates_sign` of runtime-cpp writes a manifest file. It has 176 bytes:

| Bytes | What they are |
| --- | --- |
| 0 to 3 | The number of the key, little endian |
| 4 to 111 | The manifest: size and SHA-256 of the image, its version, and which boards may take it |
| 112 to 175 | The signature |

An image can have up to 16 MB.

**The app holds no key.** It cannot sign, and it does not check the signature either: the board does that, and refuses an
image that its maker did not sign. Never put a signing key on a phone.
