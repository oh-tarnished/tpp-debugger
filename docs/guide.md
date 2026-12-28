# Guide

The yellow bar at the bottom opens the five places. It always stays in place. Hold an icon to see its name.

## Connect to a device

<table align="center">
  <tr>
    <td align="center"><img src="assets/screens/discover.png" alt="Discover: a Bluetooth device and an address" width="260"></td>
    <td align="center"><img src="assets/screens/discover-permission.png" alt="Discover asks for the Bluetooth permission" width="260"></td>
  </tr>
  <tr>
    <td align="center">Choose a device</td>
    <td align="center">Allow Bluetooth first</td>
  </tr>
</table>

1. Open **Targets**, then **Discover**. Allow Bluetooth when the app asks.
2. Choose the device. For a device in your network, use **Add address** and write it as `192.168.1.20:4000`. Fill in
   **Port of this phone** only when the device sends to a fixed port.
   For a board on a USB cable, see [USB cable](usb.md).
3. Under **What does it speak?** choose the contract, then **Start debugging**.

The Bluetooth list shows devices that advertise the Link service, and devices named `tpp-thermometer`.

## Add your own contract

<table align="center">
  <tr>
    <td align="center"><img src="assets/screens/contract.png" alt="Add contract: both files are good" width="260"></td>
    <td align="center"><img src="assets/screens/contract-problem.png" alt="Add contract: the files do not match" width="260"></td>
  </tr>
  <tr>
    <td align="center">Both files are good</td>
    <td align="center">The files do not match</td>
  </tr>
</table>

Open **Targets**, then **Add contract**. Choose the descriptor set and the `.link.json` of your service. The app checks
both, and keeps them only when you say so. [Contracts](contracts.md) shows how to make the two files.

## Health

<table align="center">
  <tr>
    <td align="center"><img src="assets/screens/health.png" alt="No problems found" width="260"></td>
    <td align="center"><img src="assets/screens/health-problem.png" alt="A call was refused" width="260"></td>
  </tr>
  <tr>
    <td align="center">All is well</td>
    <td align="center">A call was refused</td>
  </tr>
</table>

The yellow card gives the verdict for the last two minutes. **Show me where** opens the message that caused a problem.

| It says | It means |
| --- | --- |
| No problems found | Nothing was refused in the last two minutes. |
| *Name* was refused | The device refused that call. |
| It went silent | Messages stopped arriving. |
| Many messages are sent again | The connection is weak. |
| The contracts differ | The device was built with another contract. Some names may not work. |
| Nobody answers | Check that the device is on and the address is right. The app keeps trying. |
| The board is gone | The USB cable was pulled, or the board restarted. **Connect again**. |
| The link cannot be protected | The two sides do not have the same key. See [Encryption](encryption.md). |
| The device has forgotten this phone | The phone has an old pairing key. See below. |

## Traffic

<table align="center">
  <tr>
    <td align="center"><img src="assets/screens/traffic.png" alt="The list of messages" width="260"></td>
    <td align="center"><img src="assets/screens/message.png" alt="One message with its bytes" width="260"></td>
  </tr>
  <tr>
    <td align="center">The list</td>
    <td align="center">One message</td>
  </tr>
</table>

Every message, newest first. The app keeps the last 2000. Search for a name, a field or a value, or show only calls
or problems.

- **Pause** holds the list still. Messages keep arriving behind it.
- The **flag** puts a mark into the list, so that you can find a moment again.
- **Share** saves a [recording](recordings.md) and opens the share sheet.

Tap a message to see its bytes. Tap a field to see which bytes hold it.

## Calls

<table align="center">
  <tr>
    <td align="center"><img src="assets/screens/calls.png" alt="A form for a call" width="260"></td>
    <td align="center"><img src="assets/screens/calls-outside.png" alt="A value outside the rule" width="260"></td>
  </tr>
  <tr>
    <td align="center">A form for a call</td>
    <td align="center">A value outside the rule</td>
  </tr>
</table>

The app makes a form for each call in the contract, with its rules. A value outside a rule gets a warning, and the
button becomes **Send anyway**, so that you can check that the device refuses it.

## Tools

<table align="center">
  <tr>
    <td align="center"><img src="assets/screens/tests.png" alt="End-to-end tests" width="260"></td>
    <td align="center"><img src="assets/screens/break.png" alt="Break it" width="260"></td>
  </tr>
  <tr>
    <td align="center">End-to-end tests</td>
    <td align="center">Break it</td>
  </tr>
</table>

**End-to-end tests** come from the contract:

| Test | Passes when |
| --- | --- |
| *Topic* arrives | A message arrives within 15 seconds and follows its rules. |
| *Call* takes a value | The device accepts a value at the limit of a rule. |
| *Call* refuses a value | The device refuses a value just outside a rule. |
| *Call* without a required field is refused | The device refuses it. |
| An unknown call is refused | The device refuses a name that it does not serve. |
| Works after a reconnect | The session opens again after a cut, and a call is answered. |

**The tests change values on the device.** When a call is safe to repeat, the app sets the old value again at once, also
when you stop. When it cannot, the test says so. For a contract that you added, the app shows the calls and asks first. Do not run them on a machine where a wrong value can do harm.

**Break it** gets in the way of the app's own packets: it can lose 10, 30 or 50 % of them, slow them down, cut the
connection, send a wrong value, call something unknown, or send a packet twice.

**Firmware update** sends a new version to the board, lets it run on trial, and keeps it or goes back.
[Firmware update](firmware.md) has the steps. It has never run on a real board.

**Encryption** keeps the key that this phone and the device share. [Encryption](encryption.md) shows how to give one, and
what it does not promise.

## The device has forgotten this phone

<table align="center">
  <tr>
    <td align="center"><img src="assets/screens/diagnose.png" alt="Diagnose, with the steps to fix it" width="260"></td>
  </tr>
  <tr>
    <td align="center">What is wrong, and how to fix it</td>
  </tr>
</table>

This happens after the device was flashed again: it lost its pairing key and the phone kept the old one. Open the
Bluetooth settings, forget the device, come back and connect again.
