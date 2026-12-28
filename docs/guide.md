# Guide

The yellow bar at the bottom opens the five places. It slides away while you scroll down and returns when you scroll
up. Hold an icon to see its name.

## Connect to a device

<img src="../screenshots/discover-light.png" alt="Discover: a Bluetooth device and an address" width="240"> <img src="../screenshots/discover-permission-light.png" alt="Discover asks for the Bluetooth permission" width="240">

1. Open **Targets**, then **Discover**. Allow Bluetooth when the app asks.
2. Choose the device. For a device in your network, use **Add address** and write it as `192.168.1.20:4000`. Fill in
   **Port of this phone** only when the device sends to a fixed port.
3. Under **What does it speak?** choose the contract, then **Start debugging**.

The Bluetooth list shows devices that advertise the Link service, and devices named `tpp-thermometer`.

## Health

<img src="../screenshots/health-light.png" alt="No problems found" width="240"> <img src="../screenshots/health-problem-light.png" alt="A call was refused" width="240">

The yellow card gives the verdict for the last two minutes. **Show me where** opens the message that caused a problem.

| It says | It means |
| --- | --- |
| No problems found | Nothing was refused in the last two minutes. |
| *Name* was refused | The device refused that call. |
| It went silent | Messages stopped arriving. |
| Many messages are sent again | The connection is weak. |
| The contracts differ | The device was built with another contract. Some names may not work. |
| Nobody answers | Check that the device is on and the address is right. The app keeps trying. |
| The device has forgotten this phone | The phone has an old pairing key. See below. |

## Traffic

<img src="../screenshots/traffic-light.png" alt="The list of messages" width="240"> <img src="../screenshots/message-light.png" alt="One message with its bytes" width="240">

Every message, newest first. The app keeps the last 2000. Search for a name, a field or a value, or show only calls
or problems.

- **Pause** holds the list still. Messages keep arriving behind it.
- The **flag** puts a mark into the list, so that you can find a moment again.
- **Share** saves a [recording](recordings.md) and opens the share sheet.

Tap a message to see its bytes. Tap a field to see which bytes hold it.

## Calls

<img src="../screenshots/calls-light.png" alt="A form for a call" width="240"> <img src="../screenshots/calls-outside-light.png" alt="A value outside the rule" width="240">

The app makes a form for each call in the contract, with its rules. A value outside a rule gets a warning, and the
button becomes **Send anyway**, so that you can check that the device refuses it.

## Tools

<img src="../screenshots/tests-light.png" alt="End-to-end tests" width="240"> <img src="../screenshots/break-light.png" alt="Break it" width="240">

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
when you stop. When it cannot, the test says so. Do not run them on a machine where a wrong value can do harm.

**Break it** gets in the way of the app's own packets: it can lose 10, 30 or 50 % of them, slow them down, cut the
connection, send a wrong value, call something unknown, or send a packet twice.

## The device has forgotten this phone

<img src="../screenshots/diagnose-light.png" alt="Diagnose, with the steps to fix it" width="240">

This happens after the device was flashed again: it lost its pairing key and the phone kept the old one. Open the
Bluetooth settings, forget the device, come back and connect again.
