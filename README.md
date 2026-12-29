<p align="center"><img src="art/banner.png" width="640" alt="NextBoard. More keyboard for your Gboard."></p>

<h1 align="center">NextBoard</h1>

<p align="center">
  <b>Your Gboard, with everything it is missing.</b><br>
  An endless clipboard, PC keys, 58 fonts, every symbol, and a scanner that reads your own screen.<br>
  Zygisk module, free and open source.
</p>

<p align="center">
  <a href="../../releases/latest"><img src="https://img.shields.io/github/v/release/bcrtvkcs/NextBoard?style=flat-square&color=4FD8A8&label=release" alt="Release"></a>
  <a href="../../releases"><img src="https://img.shields.io/github/downloads/bcrtvkcs/NextBoard/total?style=flat-square&color=15181B&label=downloads" alt="Downloads"></a>
  <img src="https://img.shields.io/badge/Zygisk-module-4FD8A8?style=flat-square" alt="Zygisk module">
  <img src="https://img.shields.io/badge/KernelSU%20%7C%20APatch%20%7C%20Magisk-supported-15181B?style=flat-square" alt="KernelSU, APatch and Magisk">
  <img src="https://img.shields.io/badge/Android-12%2B%20arm64-3DDC84?style=flat-square&logo=android&logoColor=white" alt="Android 12+ arm64">
  <a href="LICENSE"><img src="https://img.shields.io/badge/License-Apache%202.0-4FD8A8?style=flat-square" alt="Apache License 2.0"></a>
</p>

<p align="center">
  <a href="../../releases/latest"><b>Download</b></a> &nbsp;·&nbsp;
  <a href="#install"><b>Install</b></a> &nbsp;·&nbsp;
  <a href="changelog.md"><b>What is new</b></a> &nbsp;·&nbsp;
  <a href="../../issues/new/choose"><b>Report a problem</b></a> &nbsp;·&nbsp;
  <a href="https://t.me/NextBoard_Module"><b>Telegram channel</b></a> &nbsp;·&nbsp;
  <a href="https://t.me/+c_ekegYaHdM2OGM8"><b>Chat</b></a> &nbsp;·&nbsp;
  <a href="#also-by-me"><b>COPG and Ferret</b></a>
</p>

---

You like how Gboard types. But it forgets what you copied an hour ago, it has no Ctrl key, and the symbol you need is never there.

So you try another keyboard, and miss Gboard after a day. NextBoard keeps the Gboard you have, with your languages, your theme and its
updates from Google, and puts the missing pages right into it.

## Changes in this fork

This fork of [AlirezaParsi/NextBoard](https://github.com/AlirezaParsi/NextBoard) extends terminal and PC key support for Moonlight, remote desktops, and per-app control:

* **Moonlight and forks (`com.limelight*`):** Word suggestions, auto-correction, microphone, Gboard clipboard chip pasting, NextBoard clipboard pasting, and standard PC shortcuts on the Edit page (`Ctrl+A`, `Ctrl+X`, `Ctrl+C`, `Ctrl+V`, `Ctrl+Z`, `Ctrl+Y`) all work on the streaming screen without opening a fullscreen text box in landscape.
* **Moonlight Zenith smart keyboard compatibility:** When a Moonlight fork already supplies its own smart keyboard text session, NextBoard avoids double-handling while still enabling Edit shortcuts and direct clipboard pasting.
* **Endless spacebar cursor control:** Slide left or right on Gboard's spacebar in terminals and remote apps (or in all apps via settings) to move the cursor endlessly past buffer limits in direct proportion to finger movement, with `Ctrl`/`Shift` modifier support.
* **Custom apps in the Web UI (typing mode):** Add any installed app or package prefix (`com.example*`) in the settings page to enable either **Remote / PC** mode or **Terminal** mode, alongside the built-in `com.termux` and `com.limelight*` rules.
* **Per-app PC keys interface in the Web UI:** Pick installed apps or enter package patterns (`com.limelight*`, `com.termux`, etc.) to show the Keys toolbar button only in selected apps and/or automatically open the PC Keys page when the keyboard appears there.
* **Fork updates:** Module update checks (`updateJson`) point to this fork (`bcrtvkcs/NextBoard`).

<br>

<img src="art/show/first.png" alt="Everything one tap away. The first page of NextBoard with the last clips and a button for each page">

A new button sits beside the microphone. A tap opens the PC keys. Hold it, and there is everything: what you copied last, and a page for each
thing Gboard does not have. You use another one more often? Put it behind that button instead.

The colors come from your Gboard theme, and when you change the theme, they change with it.

<br>

<img src="art/show/clipboard.png" alt="Nothing you copy gets lost. The clipboard page with a pinned command, a picture and a note">

Texts, pictures and new screenshots stay until you delete them. Search in all of them, pin the ones you need every day, edit one before
you paste it, or select ten and paste them together. Even a text as long as a book does not slow the keyboard down.

Give your address a short word, type it in any app, and the address is there to tap. And what nobody else should see goes behind your
fingerprint.

<br>

<img src="art/show/parts.png" alt="Just the link or just the code. A message about a parcel in the clipboard, with a button for its link and one for its code">

Everybody sends you the whole message, and you only need the code in it. Links, numbers and email addresses have buttons of their own on each
clip, and one tap pastes just that. Looking for a link from last week? One tap shows only the clips that have one.

<br>

<img src="art/show/scan.png" alt="Scan the code on your own screen. A code in an app, and below it the link and the texts that were read from it">

Somebody sent you a QR code, and now you need a second phone to scan it? Not anymore. Tap Scan, choose what is on the screen or the app you
were in a moment ago, and the link is there to tap. It reads barcodes too, and text in apps that do not let you select it. The camera and your
pictures work as well.

<br>

<img src="art/show/keys.png" alt="Ctrl, Esc, Tab and F keys in your Gboard. The keys page below a terminal">

Esc, Tab, Ctrl, Alt, Shift, Win, Home, End, PgUp, PgDn, arrows and F1 to F12. Tap Ctrl, go back to the letters, press C, and it is Ctrl+C. For
Termux, remote desktops, code editors and everything else that was made for a real keyboard.

In Termux, Select all on the Edit page takes the whole line you are typing. Delete it, or type or paste over it. In Moonlight and other
remote desktop apps, the Edit page sends standard PC shortcuts (`Ctrl+A`, `Ctrl+X`, `Ctrl+C`, `Ctrl+V`, `Ctrl+Z`, `Ctrl+Y`).

<br>

<img src="art/show/termux.png" alt="Gboard finishes your words in Termux. Suggestions above the keys while a command is typed">

In Termux, Moonlight and its forks (`com.limelight*`), or any extra terminal and remote app you choose on the settings page, Gboard normally
only gives you letters. With NextBoard you can have its word suggestions there, with or without correction, and you can also limit or
auto-open the PC keys page for specific apps. It is off until you want it.

<br>

<img src="art/show/fonts.png" alt="58 fonts that everyone can see. The word Hello in five fonts above the keyboard">

𝓼𝓬𝓻𝓲𝓹𝓽, 𝖌𝖔𝖙𝖍𝖎𝖈, 𝕠𝕦𝕥𝕝𝕚𝕟𝕖 and more. Type your words, see them in every font above the keys and tap one. For names, bios, captions and
chats, and nobody has to install anything to see them. Persian and Arabic have fonts of their own.

<br>

<img src="art/show/symbols.png" alt="Every symbol your phone can draw. The symbols page with Egyptian pictures">

Brackets and math first, because you need them most. Then arrows, Greek, currency, hearts and cute ones, down to the pictures of old Egypt.
Search by name, and the ones you use stay on top.

<br>

<img src="art/show/look.png" alt="Your own font on every key. Gboard with handwritten letters">

Take any font file from your storage and the whole keyboard wears it. Your own emoji set works the same way.

<br>

<img src="art/show/calculator.png" alt="Sums, right where you type. The calculator page with 12 times 8, and the sum in a chat above it">

Type 12*8 in any app and the result stands above the letters, alone or with the sum. Tap the one you want to write. There is a page with roots,
powers, π and sin too.

<br>

## Gboard alone, and with NextBoard

| | Gboard | With NextBoard |
|---|---|---|
| What you copied yesterday | Gone after an hour, unless you pinned it | Still there |
| Several clips pasted in one go | No | Yes |
| Only the link or the number out of a message | No | One tap |
| A short word for a long text | In its personal dictionary | Yes, for any clip |
| Clips behind your fingerprint | No | Yes |
| Words typed in the wrong language | Delete and type again | One tap types them again |
| Ctrl, Alt, Esc, Tab, F1 to F12 | No | One tap away |
| QR codes and barcodes | No | From the camera, a picture or the screen |
| Word suggestions in Termux, Moonlight and custom apps | No | Yes, if you like |
| Endless spacebar cursor | No | Yes |
| Per-app PC keys button and auto-open | No | Yes |
| Symbols | The common ones | All your phone can draw, with search |
| Emoji where an app refuses them | No | Yes |
| Your own font and emoji set | No | Yes |
| Calculator | No | While you type 12*8, and on a page of its own with √, π and sin |
| Your clips in a backup | No | Yes, with a password if you like |
| Languages, themes, typing, updates | Yes | Yes, it is the same Gboard |

And a few things you find on the way:

<table>
<tr>
<td width="33%" align="center" valign="top"><img src="art/screens/edit.png" alt="Select, cut and undo"><br><sub>Select, cut, undo and jump by word, with big buttons</sub></td>
<td width="33%" align="center" valign="top"><img src="art/screens/search.png" alt="Find a symbol by its name"><br><sub>Find a symbol by its name</sub></td>
<td width="33%" align="center" valign="top"><img src="art/screens/settings.png" alt="Settings in your root app"><br><sub>Settings in your root app, in 12 languages</sub></td>
</tr>
</table>

## Install

### Requirements

| What | Which |
|---|---|
| Android | 12 or newer, arm64 |
| Root | KernelSU, APatch or Magisk |
| Zygisk | **Magisk:** built in, switch it on in its settings<br>**KernelSU and APatch:** the module [Zygisk Next](https://github.com/Dr-TSNG/ZygiskNext) or [ReZygisk](https://github.com/PerformanC/ReZygisk) |
| Keyboard | [Gboard](https://play.google.com/store/apps/details?id=com.google.android.inputmethod.latin). Scan also needs Google Play services |

### Steps

1. If Zygisk was off, switch it on and restart the phone once.
2. Download `NextBoard-x.y.z.zip` from the [latest release](../../releases/latest). Leave it zipped.
3. Open the modules page of your root app, choose to install from storage and pick the zip. The installer checks your phone and tells you if
   something is missing.
4. Restart the phone.
5. Tap into any text field. The new button beside Gboard's microphone opens the PC keys. Hold it for all the rest.

### Settings

In KernelSU and APatch, tap NextBoard in the list of modules. In Magisk, open it with
[KsuWebUI](https://github.com/5ec1cff/KsuWebUIStandalone).

Going to a new phone? Save a backup there, copy the file into Download on the new one, and bring it back on its settings page. A backup without
a password can be read by anyone who gets the file.

### If the button is missing

* Zygisk is on, and NextBoard is on in the list of modules.
* Gboard is the keyboard you are using right now.
* Gboard is not on the DenyList of Magisk or of your Zygisk module.
* Still nothing? Write a report on the settings page, under Backup, and add it to a [new issue](../../issues/new/choose).

### Update and remove

Your root app tells you when a new version is out. Install it like the first one.

To remove NextBoard, remove the module and restart the phone. Gboard is then as it was. The clips you saved stay in its folder until you clear
Gboard's storage in Android's settings.

## Your data

You should not have to believe me, so here is the whole source, and GitHub builds the zip of every release from it
[where everyone can watch](../../actions/workflows/release.yml).

* No server, no account, no ads. NextBoard sends nothing anywhere, there is no internet code in it.
* What you copy is kept on your phone only, in Gboard's own folder. Other apps cannot open it, unless you gave them root.
* Passwords that an app marks as such are not kept, and password fields are left alone.
* Locked clips are hidden behind your fingerprint or PIN, not encrypted. An app that you gave root can still read them.
* Scan reads with the Google Play services on your phone.
* Gboard itself is still Google's app. What it learns and sends is up to you in its own settings.

Look for yourself: [the clipboard](java/dev/nextboard/Clips.java), [the scanner](java/dev/nextboard/Scan.java),
[typing in Termux](java/dev/nextboard/Terminal.java), [backups](java/dev/nextboard/Backup.java) and
the parts that run with root, for [Scan](module/service.sh) and for [the settings page](module/settings.sh).

## Questions

**Does it replace Gboard?** No. It is your own Gboard with more pages in it. Remove the module and Gboard is as before.

**Does it survive a Gboard update?** Yes, updates come from Google as always. If a new Gboard ever fails to start three times in a row,
NextBoard turns itself off, so you always have a keyboard.

**Where are the new pages?** Clipboard, Text editing and Scan text in Gboard's menu open them, and so do the button beside the microphone and
the heart under the emoji.

**A tapped clip is typed instead of pasted?** That works in apps that do not allow pasting. On the settings page you can choose Android's own
paste.

**Scan does not read my language.** Text on the screen comes out exact in every language. In pictures and through the camera it knows Latin
letters, like English, Spanish or German. Codes work with all of them.

**Can I build or change it myself?** Yes, [here is how](CONTRIBUTING.md).

**Something does not work.** On the settings page, under Backup, NextBoard writes a report into Download. Look through it, then open a
[new issue](../../issues/new/choose) and add it.

**Where do I ask, and where are the news?** Every new version is posted in the [Telegram channel](https://t.me/NextBoard_Module), and in the
[chat](https://t.me/+c_ekegYaHdM2OGM8) you can ask or tell me what is missing.

You like it? A star helps others to find it.

## Also by me

<table>
<tr>
<td width="50%" align="center" valign="top"><a href="https://github.com/AlirezaParsi/COPG"><img src="art/more/copg.png" alt="COPG"></a><br>
<b><a href="https://github.com/AlirezaParsi/COPG">COPG</a></b><br>
Your games see a flagship phone and open the high FPS and HD graphics they keep for it. For each app its own device, CPU and more.</td>
<td width="50%" align="center" valign="top"><a href="https://github.com/AlirezaParsi/ferret-releases"><img src="art/more/ferret.png" alt="Ferret"></a><br>
<b><a href="https://github.com/AlirezaParsi/ferret-releases">Ferret</a></b><br>
999,999 coins in your games, gems, levels and speed too. Memory scanner and code injection, for players and for developers.</td>
</tr>
</table>

---

Copyright 2026 AlirezaParsi, under the [Apache License 2.0](LICENSE). The name NextBoard and its logo are not part of the license.
NextBoard has no connection with Google. Gboard is a trademark of Google LLC.
