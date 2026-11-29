# usbserial (vendored)

Unmodified copy of the driver sources of
[usb-serial-for-android](https://github.com/mik3y/usb-serial-for-android) **v3.9.0**
by mik3y and contributors, MIT License (see `LICENSE.txt`).

It provides user-space drivers for USB serial adapters (CDC-ACM, CH340/CH341,
CP210x, FTDI, PL2303) over the Android USB host API, without root.

The library is only published on JitPack, so the sources are kept here to make
builds reproducible without an extra Maven repository. To update, copy
`usbSerialForAndroid/src/main/java` from a newer release tag.
