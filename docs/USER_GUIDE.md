# Matou user guide

Matou is an Android SSH / Telnet / USB serial client inspired by [KiTTY](https://github.com/cyd01/KiTTY), the
PuTTY fork. If you know KiTTY, you will recognize saved sessions, auto-login and startup commands
(KiTTY's *autocommand*). Matou is an independent project, not affiliated with KiTTY or PuTTY.

> The interface is available in English and French and follows your phone's language
> (Android 13 and later can also set a language for Matou alone in *Settings › Apps › Matou › Language*).
> This guide quotes the English labels.

- [Sessions](#sessions)
- [SSH authentication](#ssh-authentication)
- [Private keys](#private-keys)
- [Host keys](#host-keys)
- [Port forwarding](#port-forwarding)
- [Telnet and raw TCP](#telnet-and-raw-tcp)
- [USB serial](#usb-serial)
- [Startup commands](#startup-commands)
- [Using the terminal](#using-the-terminal)
- [Tabs and the menu](#tabs-and-the-menu)
- [File transfer (SFTP / SCP)](#file-transfer-sftp--scp)
- [Session logging](#session-logging)
- [Themes and fonts](#themes-and-fonts)
- [Background connections](#background-connections)
- [Security notes](#security-notes)
- [Troubleshooting](#troubleshooting)

## Sessions

The home screen lists your saved sessions, most recently used first.

| Action | How |
|---|---|
| Connect | Tap a session |
| Edit, duplicate, delete | Long-press a session |
| New session | **＋** in the toolbar |
| One-off connection | **⚡** in the toolbar |
| Back to open sessions | **Open (n)** in the toolbar |
| Quit Matou | **⋮ › Quit**: closes every connection and exits the app (asks first if sessions are open) |

### Session fields

| Field | Notes |
|---|---|
| Name | Optional. Defaults to `user@host`. |
| Protocol | SSH, Telnet, raw TCP or Serial (USB). Changing it updates the default port (22 / 23). |
| Host, Port | Host name, IPv4 or IPv6 address. |
| User | For SSH, asked at connection time if empty. For Telnet, sent on the login prompt. |
| Password | Leave empty to be asked each time. The eye icon shows or hides what you type. |
| Private key | SSH only. See [Private keys](#private-keys). |
| Passphrase | Passphrase of the private key. Leave empty to be asked. |
| Startup commands | One command per line, sent after login. |
| Serial settings | Serial only: adapter, speed, data bits, parity, stop bits, flow control, local echo. See [USB serial](#usb-serial). |
| Login / password prompt | Telnet and serial. Text that triggers auto-login (default `login:` and `password:`). |
| Port forwarding | SSH only. See [Port forwarding](#port-forwarding). |
| Theme, font size | Colors and text size for this session. |
| Terminal type | Value of `$TERM` announced to the server (default `xterm-256color`). |
| Keep-alive | Seconds between SSH keep-alive messages. `0` disables them. |
| Backspace sends Ctrl+H | For servers or devices that expect `^H` instead of `DEL` (`^?`). |
| Swipe browses command history | Default [swipe mode](#swipe-mode) for this session. |
| Legacy SSH algorithms | Enables ssh-rsa (SHA-1), DSA, CBC ciphers and SHA-1 key exchanges. |
| Session logging | Start a log file automatically on each connection. See [Session logging](#session-logging). |

### Quick connect

Accepted formats:

```
server.example.com            SSH, port 22, user asked
alex@server.example.com       SSH, user alex
alex@192.168.1.10:2222        SSH on port 2222
alex@[2001:db8::1]:22         IPv6
telnet://192.168.1.1          Telnet, port 23
telnet://router:2323          Telnet on port 2323
raw://10.0.0.5:4001           Raw TCP (serial-over-IP servers, MUD…)
serial://115200               USB serial, first adapter found, 115200 8N1
serial://9600 7E1             USB serial at 9600 bauds, 7 data bits, even parity
```

Quick connections are not saved.

## SSH authentication

Matou tries, in order: **public key** (if a key is set), **keyboard-interactive**, then **password**.

- A saved password is tried once. If it is rejected, you are asked for the password.
- Two-factor prompts (TOTP, Duo…) arrive as keyboard-interactive questions and are shown in a dialog.
- If neither a key nor a password is configured, you are asked for the password.

## Private keys

In the session editor, under **Private key (SSH)**:

- **Import…** picks a key file from your phone (Downloads, Drive, USB…). Supported formats:
  - OpenSSH (`-----BEGIN OPENSSH PRIVATE KEY-----`): ed25519, ECDSA, RSA
  - PEM / PKCS#1 / PKCS#8 (`-----BEGIN RSA PRIVATE KEY-----`, …)
  - **PuTTY `.ppk`** versions 2 and 3, so the keys you already use with PuTTY or KiTTY work as they are
  - Encrypted keys: enter the passphrase in the session, or leave it empty to be asked
- **Generate** creates a new **ed25519** key pair. The public key is shown so you can copy it.
  Long-press the key line later to copy the public key again.
- **Remove** detaches the key from the session.

The key is copied into the app's private storage, so you can delete the original file afterwards.
Other apps cannot read it.

To authorize a generated key on a server, append the public key to `~/.ssh/authorized_keys`:

```sh
echo 'ssh-ed25519 AAAA… matou@android' >> ~/.ssh/authorized_keys
chmod 600 ~/.ssh/authorized_keys
```

## Host keys

On the first connection to a server, Matou shows its key fingerprint and asks whether to trust it.
Accepted keys are stored in the app's `known_hosts` file. If a server's key changes later, you get
a warning and can refuse the connection: do so unless you know the server was reinstalled.

## Port forwarding

Add one rule per line in **Port forwarding (SSH)**. Lines starting with `#` are ignored.

| Rule | Meaning |
|---|---|
| `L 8080:localhost:80` | Phone port 8080 → port 80 seen from the server |
| `L 0.0.0.0:8080:intranet:80` | Same, but reachable from other devices on your Wi-Fi |
| `L 5900:192.168.1.20:5900` | Reach a VNC server on the remote LAN |
| `R 2222:localhost:22` | Server port 2222 → port 22 on the phone side |

The general form is `L [bind_address:]port:host:host_port` or `R port:host:host_port`. Without a bind
address, local rules listen on `127.0.0.1` only. The terminal shows each forward as it is set up,
including failures (port already in use, refused by the server).

Forwards stay open as long as the session is connected, including in the background.

## Telnet and raw TCP

**Telnet** negotiates echo, suppress-go-ahead, terminal type and window size (NAWS), so full-screen
programs get the right size.

**Auto-login**: if the session has a user and/or password, Matou waits for the login prompt, sends
the user, waits for the password prompt and sends the password. Prompts are matched without regard
to case and ignore color codes. Change the prompt texts for devices that use something else, for
example `Username:` on Cisco equipment.

**Raw TCP** sends and receives bytes as they are, without any negotiation. Use it for serial-over-IP
servers (ser2net), MUDs, or debugging text protocols.

> Telnet sends everything, passwords included, in clear text. Prefer SSH whenever the device supports it.

## USB serial

Matou can be a pocket serial terminal: plug a USB serial adapter into the phone and talk to the
console port of a router, switch, NAS, single-board computer or microcontroller. No root is needed.

**What you need**

- A phone with USB OTG (host mode). Almost all recent phones have it.
- A USB OTG adapter or cable (USB-C or micro-USB to USB-A), unless the adapter already has the right plug.
- A USB serial adapter or board. Supported chips:

  | Chip | Typical hardware |
  |---|---|
  | CH340 / CH341 | The cheapest adapters (about 2 €), Arduino Nano clones, many ESP8266 / ESP32 boards |
  | CP210x (CP2102, CP2104…) | Common adapters, ESP32 DevKit boards |
  | FTDI (FT232R, FT2232H, FT230X…) | Quality adapters, Cisco-style console cables |
  | PL2303 | Older adapters and console cables |
  | CDC-ACM | Arduino Uno / Leonardo, Raspberry Pi Pico, STM32, ESP32-S2/S3/C3 native USB |

  For an RS-232 port (DB9, Cisco RJ45 console), use an adapter with an RS-232 level shifter, not a
  bare 3.3 V / 5 V TTL adapter. For TTL boards, cross TX and RX and connect GND.

**Creating a session**

1. Tap **＋**, choose **Serial (USB)** as the protocol.
2. Plug the adapter, tap **Refresh** and pick it in the list, or leave **Automatic** to use the first
   adapter found. Matou remembers the adapter by its USB vendor and product IDs.
3. Set the speed (for example 9600 for most network equipment, 115200 for Linux boards and ESP32) and
   the frame format (8N1 by default).
4. Tap the session. The first time, Android asks to allow Matou to use the USB device.

When you plug an adapter, Android may also offer to open Matou. If you tick *Always open Matou*, it
won't ask for USB access again for this adapter.

**Settings**

| Setting | Notes |
|---|---|
| Speed | Any value from 50 to 12,000,000 bauds; the list offers the common ones. Not every chip can do every speed. |
| Data bits, parity, stop bits | 8N1 by default. Use 7E1 for some old equipment. |
| Flow control | None by default. RTS/CTS and DTR/DSR need the wires on the adapter. XON/XOFF works on any adapter. Matou tells you if the chip cannot do the one you chose. |
| Local echo | Shows what you type, for devices that don't echo characters back. |
| User, password, prompts | Auto-login on the console's `login:` / `password:` prompts, like Telnet. |

Matou turns DTR and RTS on when it opens the port, like PuTTY and `screen`. On Arduino boards this
resets the board, so you see its startup messages.

**Unplugging**: the terminal shows *adapter unplugged*. Plug it back and press <kbd>Enter</kbd> to
reopen the port. Serial sessions stay open in the background like network sessions.

## Startup commands

Commands listed in **Startup commands** are sent one per line once the connection is ready (after
auto-login for Telnet). Examples:

```
cd /var/log
tmux attach || tmux new
sudo -i
```

## Using the terminal

### Gestures

| Gesture | Effect |
|---|---|
| Tap | Show the keyboard. In mouse-aware apps (htop, mc, tmux), also sends a click. |
| Swipe up / down | Depends on the swipe mode (see below). In full-screen apps (less, man, vim), always sends arrow keys. In mouse-aware apps, sends wheel events. |
| Pinch | Change the font size (saved in the session). |
| Long-press, then drag | Select text. Release to get **Copy / Paste / Copy all**. |
| Tap during a selection | Cancel it. |

### Swipe mode

Vertical swipes on the shell prompt can do one of two things:

| Mode | Button label | Swipe down | Swipe up |
|---|---|---|---|
| Scroll (default) | **⇅ Scroll** | Scroll back through the terminal output | Scroll forward |
| History | **⇅ Hist.** (green) | ↑: previous command in the shell history | ↓: next command |

Tap the **⇅** button at the start of the extra keys bar to switch modes. The choice is saved in the
session; you can also set it in the session editor (*Swiping browses the command history*).

### Extra keys bar

| Key | Behavior |
|---|---|
| **Ctrl**, **Alt** | Tap: applies to the next key only (highlighted). Long-press: locked (orange) until tapped again. |
| **⇅ Scroll / ⇅ Hist.** | Switch the [swipe mode](#swipe-mode) |
| **Esc** | Escape |
| **Tab**, arrows, **Home** / **End**, **PgUp** / **PgDn**, **Del** | Tab, arrows, Home / End, Page Up / Down, Delete |
| `\| - / ~ \ * & > < :` | Symbols that are awkward to reach on touch keyboards |
| **F1** … **F12** | Function keys (scroll the bar to the right) |

Examples: **Ctrl** then `c` sends Ctrl+C; **Ctrl** then `d` sends Ctrl+D; **Alt** then `b` moves one word back in bash.

### Hardware keyboards

Physical keyboards work, including Ctrl, Alt, arrows, function keys and Esc.
<kbd>Ctrl</kbd>+<kbd>Shift</kbd>+<kbd>V</kbd> pastes the clipboard.

### Disconnection

When the connection drops, the reason is printed in red. Press <kbd>Enter</kbd> to reconnect.

## Tabs and the menu

Each connection opens in a tab at the top of the screen. The dot shows its state:
● connected, ◌ connecting, ○ disconnected.

- Tap a tab to switch to it; long-press it to close it.
- **+** opens the session list to start another connection.
- **⋮** opens the menu: *Paste*, *Copy whole history*, *Duplicate session*, *Reconnect*, *Reset terminal*,
  *Theme*, *Larger text* / *Smaller text*, *Files (SFTP / SCP)* (SSH only), *Start logging…* /
  *Stop logging*, *Close tab*.

## File transfer (SFTP / SCP)

In an SSH tab, open **⋮ › Files (SFTP / SCP)**. The file browser uses the connection that is already
open: no second login.

- The current folder is shown at the top. It starts in your home folder. Tap the path to type another one.
- Tap a folder to open it, **..** or **⬆** to go up. Tap a file to **download** it: Android asks where to
  save it (Downloads, Drive, a USB stick…).
- Long-press an item for *Download*, *Rename*, *Delete* (empty folders only) and *Copy path*.
- The menu has *Upload files…* (pick one or more files on the phone; they go to the current folder and
  replace files with the same name), *New folder*, *Refresh*, *Go to folder* and *Show hidden files*.
- A progress window shows each transfer. *Cancel* stops it.

**SCP.** Some routers, NAS and embedded boards (often running Dropbear) have no SFTP server. When SFTP
is refused, Matou offers SCP instead; you can also switch with **⋮ › Use SCP**. SCP cannot list
folders, so you type the path of the file to download, or the folder to upload into (`.` is your
home folder). The server needs the `scp` command.

## Session logging

Matou can write everything a session prints to a file, like PuTTY's and KiTTY's session logging.

| Mode | Content |
|---|---|
| Printable output | Plain text: colors and other escape codes removed, CR LF turned into LF. Best for reading or searching. |
| All session output | The raw bytes received, escape codes included. Replay it with `cat` in a terminal. |

- **One-off log:** **⋮ › Start logging…** in the terminal, then pick the mode. **⋮ › Stop logging** closes the file.
- **Always log a session:** in the session editor, under *Session logging*, pick a mode. A new file
  starts with each connection.
- **Where:** tap *Log folder…* (session list menu, session editor or the start dialog) to pick a folder
  with the Android picker, for example *Documents/Matou*. Until you pick one, logs go to the app's own
  folder `Android/data/fr.ajefr.matou/files/logs`.
- Files are named `<session>-<yyyyMMdd-HHmmss>.log` and start with a header line giving the date and host.
- Only what the server sends is logged. What you type appears only as the server echoes it, so
  passwords typed at a prompt are not written (the server does not echo them).

## Themes and fonts

Built-in themes: Matou night (default), PuTTY classic, Solarized dark, Solarized light, Dracula,
Gruvbox, Nord and Green phosphor. Pick one in the session editor or from the **⋮** menu: the
choice is saved in the session.

Programs can change colors at run time (OSC 4/10/11), for example base16 shell scripts.
*Reset terminal* restores the theme.

## Background connections

While at least one session is open, Matou shows a persistent notification and runs a foreground
service so that Android does not close the connections. On Android 13 and later, allow
notifications when asked so the notification can be shown. The notification's **Quit** action
closes every connection and stops the service, like **⋮ › Quit** in the session list.

Some manufacturers (Xiaomi, Huawei, Samsung…) still kill background apps aggressively. If
connections drop when the screen is off, exempt Matou from battery optimization in the system settings.

## Security notes

- Passwords and passphrases are encrypted with a key held in the Android Keystore. The key never
  leaves the device and cannot be extracted, even with a backup.
- Private keys, `known_hosts` and the session list are stored in app-private storage. Android
  backups are disabled for the app.
- Host keys are always verified. Only accept an unknown key if you can check its fingerprint.
- The *legacy algorithms* option weakens security: enable it only for devices that need it.
- Session logs can contain sensitive output (configuration files, tokens printed by commands). Pick a
  log folder that other apps cannot read if this matters, and delete logs you no longer need.

## Troubleshooting

| Symptom | Fix |
|---|---|
| `Algorithm negotiation fail` | The server only supports old algorithms. Enable **Allow legacy SSH algorithms**. |
| `Auth fail` | Wrong password or key, or the key is not in `authorized_keys`. Check the server logs (`/var/log/auth.log`). |
| `UnknownHostKey` / `reject HostKey` | You refused the host key, or it changed. Accept it if you trust the server. |
| Backspace prints `^?` or `^H` | Toggle **Backspace sends Ctrl+H** in the session. |
| Colors look wrong or the layout is broken | Set **Terminal type** to `xterm-256color`, or `xterm` / `vt100` on very old systems. |
| Lines are cut or wrap badly after a rotation | Most programs redraw on resize. Press Ctrl+L or run `reset`. |
| Telnet auto-login does nothing | Adjust the login and password prompt texts to match what the device prints. |
| `no USB serial adapter found` | Check the OTG cable and that OTG is enabled (some phones have a setting for it). Try another cable: some only charge. |
| `USB access refused` | Reopen the session and allow access, or tick *Always open Matou* when Android asks after plugging the adapter. |
| Serial output is garbage | Wrong speed or frame format. Try 9600 and 115200, and 8N1. |
| Nothing appears on a serial console | Press <kbd>Enter</kbd>. Check TX/RX crossing and GND. Enable **Local echo** if your typing is not shown. |
| The connection drops in the background | See [Background connections](#background-connections), and set a keep-alive (for example 30 s). |
