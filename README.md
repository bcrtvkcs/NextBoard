<p align="center"><img src="art/show/banner.png" width="804" alt="NextBoard. More keyboard for your Gboard. Zygisk module"></p>

<p align="center">
  <b>Keep your Gboard. Get everything it is missing.</b><br>
  An endless clipboard, PC keys, a screen scanner, 58 fonts and every symbol.<br>
  Free, open source, no ads.
</p>

<p align="center">
  <a href="../../releases/latest"><img src="https://img.shields.io/github/v/release/bcrtvkcs/NextBoard?style=flat-square&label=Download&labelColor=15181B&color=4FD8A8" alt="Download the latest release"></a>
  <a href="../../releases"><img src="https://img.shields.io/github/downloads/bcrtvkcs/NextBoard/total?style=flat-square&label=Downloads&labelColor=15181B&color=4FD8A8" alt="Downloads"></a>
  <a href="#install"><img src="https://img.shields.io/badge/Android%2012%2B-KernelSU%20%7C%20APatch%20%7C%20Magisk-4FD8A8?style=flat-square&labelColor=15181B" alt="Android 12 or newer, with KernelSU, APatch or Magisk"></a>
</p>

<p align="center">
  <a href="#install"><b>Install</b></a> &nbsp;·&nbsp;
  <a href="changelog.md"><b>What is new</b></a> &nbsp;·&nbsp;
  <a href="https://t.me/NextBoard_Module"><b>Telegram</b></a> &nbsp;·&nbsp;
  <a href="https://t.me/+c_ekegYaHdM2OGM8"><b>Chat</b></a>
</p>

## Changes in this fork

This fork of [AlirezaParsi/NextBoard](https://github.com/AlirezaParsi/NextBoard) extends terminal and PC key support for Moonlight, remote desktops, and per-app control:

* **Moonlight and forks (`com.limelight*`):** Word suggestions, auto-correction, microphone, Gboard clipboard chip pasting, NextBoard clipboard pasting, and standard PC shortcuts on the Edit page (`Ctrl+A`, `Ctrl+X`, `Ctrl+C`, `Ctrl+V`, `Ctrl+Z`, `Ctrl+Y`) all work on the streaming screen without opening a fullscreen text box in landscape.
* **Moonlight Zenith smart keyboard compatibility:** When a Moonlight fork already supplies its own smart keyboard text session, NextBoard avoids double-handling while still enabling Edit shortcuts and direct clipboard pasting.
* **Endless spacebar cursor control:** Slide left or right on Gboard's spacebar in terminals and remote apps (or in all apps via settings) to move the cursor endlessly past buffer limits in direct proportion to finger movement, with `Ctrl`/`Shift` modifier support.
* **Custom apps in the Web UI (typing mode):** Add any installed app or package prefix (`com.example*`) in the settings page to enable either **Remote / PC** mode or **Terminal** mode, alongside the built-in `com.termux` and `com.limelight*` rules.
* **Per-app PC keys interface in the Web UI:** Pick installed apps or enter package patterns (`com.limelight*`, `com.termux`, etc.) to show the Keys toolbar button only in selected apps and/or automatically open the PC Keys page when the keyboard appears there.
* **Floating and resized keyboard alignment:** Accurate layout and button scaling in Gboard's floating and resized keyboard modes, plus Space and Turkish keyboard shortcut chords.
* **Fork updates:** Module update checks (`updateJson`) point to this fork (`bcrtvkcs/NextBoard`).

<br>

<p align="center">
  <img src="art/show/clipboard.png" width="400" alt="What you copy stays. The clipboard page: search, filters, and a message with a button for its link and one for its code">
  <img src="art/show/keys.png" width="400" alt="Ctrl, Esc, Tab and F1 to F12. The keys page in Gboard">
  <img src="art/show/fix.png" width="400" alt="Mistakes, fixed in one tap. A sentence with mistakes, the same one without them, and the buttons Tidy, Fix and Cleaner">
  <img src="art/show/scan.png" width="400" alt="Scan the code on your own screen. A QR code, and below it the link and the texts that were read, each with a copy button">
  <img src="art/show/fonts.png" width="400" alt="58 fonts everyone can see. The word Hello in five fonts above the letters">
  <img src="art/show/symbols.png" width="400" alt="Every symbol your phone can draw. The symbols page with Egyptian pictures">
</p>

<p align="center"><img src="art/show/themes.png" width="804" alt="One page of NextBoard, each column in another Gboard theme"></p>
<p align="center">It takes the colors of your Gboard theme, whichever you choose.</p>

## What you get

* **Clipboard:** texts, pictures and screenshots stay until you delete them. Gboard drops them after an hour
* **Only the link, only the code:** every link, number and email in a clip has a button of its own
* **PC keys:** Ctrl, Alt, Esc, Tab, arrows, Home, End and F1 to F12, for Termux and remote desktops (with per-app visibility and auto-open in settings)
* **Fix it:** Tidy repairs copied commands with broken lines. Fix and Cleaner correct your text with an AI and a free key of your own
* **Scan:** QR codes, barcodes and text, from your screen, the last app, a picture or the camera
* **Dates in your other language:** type 30 Dec 2026 and get ‏۹ دی ۱۴۰۵ with one tap, or the other way round
* **Sums while you type:** 12*8 shows 96 above the letters. There is a page with √, π and sin too
* **Short words:** name a clip addr, type addr in any app, tap it
* **Locked clips:** behind your fingerprint or PIN
* **Wrong keyboard language?** One tap types the word again in the right one
* **Endless spacebar cursor:** slide left or right on the spacebar in terminals and remote apps (or all apps) to move past buffer limits
* **In Termux, Moonlight and custom apps:** word suggestions, auto-correction and remote desktop Edit shortcuts, if you want them
* **Your own font and emoji** on the whole keyboard
* **Backup** of your clips and settings, with a password if you like

Typing, languages, themes and updates stay Google's. It is the same Gboard.

## Install

You need Android 12 or newer (arm64), [Gboard](https://play.google.com/store/apps/details?id=com.google.android.inputmethod.latin), and KernelSU, APatch or Magisk with Zygisk.

1. **Zygisk on.** Magisk has it in its settings. KernelSU and APatch need the module [Zygisk Next](https://github.com/Dr-TSNG/ZygiskNext) or [ReZygisk](https://github.com/PerformanC/ReZygisk).
2. **Get the zip** from the [latest release](../../releases/latest) and install it in your root app. Do not unpack it.
3. **Restart** the phone.

Now tap into any text field. There is a new button beside the microphone: **tap it for the PC keys, hold it for everything else.**

<details>
<summary><b>The button is not there</b></summary>

* Is Zygisk on, and NextBoard on in the list of modules?
* Is Gboard the keyboard you are using right now?
* Gboard must not be on the DenyList of Magisk or of your Zygisk module.
* Still nothing? In the settings, behind the ⓘ on top, NextBoard writes a report. Look through it and add it to a [new issue](../../issues/new/choose).

</details>

<details>
<summary><b>Settings, backup and a new phone</b></summary>

In KernelSU and APatch, tap NextBoard in the list of modules. In Magisk, open it with [KsuWebUI](https://github.com/5ec1cff/KsuWebUIStandalone). The settings speak 12 languages.

Going to a new phone? Save a backup, copy the file into Download on the new one, and bring it back in the settings there. Anyone who gets a backup without a password can read it.

</details>

<details>
<summary><b>Update and remove</b></summary>

Your root app tells you when a new version is out. Install it like the first one.

To remove it, remove the module and restart. Gboard is then as it was. Your saved clips stay in its folder until you clear Gboard's storage in Android's settings.

</details>

## Your data stays yours

* No server, no account, no ads. What you copy stays on your phone, in Gboard's own folder
* Password fields are left alone, and passwords an app marks as such are not kept
* While the phone is locked, nobody can open your clips, Scan or Fix it
* **One thing can go out, and only if you set it up:** when you tap Fix or Cleaner, the text goes to the AI you chose, with your own key. Without a key they do nothing
* The whole source is here, and GitHub builds every release from it [in the open](../../actions/workflows/release.yml)

<details>
<summary><b>The small print</b></summary>

* Fix and Cleaner send the text in the field, or the part you selected. In an empty field, a game or a terminal it can be your last clip, and you see it before. Never from password fields or in private mode. In Termux a single word is not sent, because it could be a password. What the provider does with it is up to its terms.
* The key is locked with the key store of your phone. It is in no backup and in no report. The versions of your text are kept for one day.
* Locked clips are hidden behind your fingerprint or PIN, not encrypted. An app that you gave root can still read all clips.
* Scan reads with the Google Play services on your phone.
* Gboard itself is still Google's app. What it learns and sends is up to you in its own settings.

Look for yourself: [the clipboard](java/dev/nextboard/Clips.java), [the scanner](java/dev/nextboard/Scan.java), [typing in Termux](java/dev/nextboard/Terminal.java), [backups](java/dev/nextboard/Backup.java), [the only file that uses the internet](java/dev/nextboard/Ai.java), and what runs with root, for [Scan](module/service.sh) and for [the settings](module/settings.sh).

</details>

## Questions

**Does it survive a Gboard update?** Yes. If a new Gboard ever fails to start three times in a row, NextBoard turns itself off, so you always have a keyboard.

**A clip is typed instead of pasted?** That works in apps that do not allow pasting. You can choose Android's own paste in the settings.

**Scan does not read my language?** On the screen it reads every language. In pictures and through the camera it knows Latin letters. Codes always work.

**Something is wrong, or missing?** Tell me in the [chat](https://t.me/+c_ekegYaHdM2OGM8) or open an [issue](../../issues/new/choose). Want to build or change it yourself? [Here is how](CONTRIBUTING.md).

If you like it, a star helps others to find it.

## Also by me

<a href="https://github.com/AlirezaParsi/COPG"><img src="art/more/copg.png" width="400" alt="COPG"></a>
<a href="https://github.com/AlirezaParsi/ferret-releases"><img src="art/more/ferret.png" width="400" alt="Ferret"></a>

**[COPG](https://github.com/AlirezaParsi/COPG):** your games see a flagship phone and open the high FPS and HD graphics they keep for it.<br>
**[Ferret](https://github.com/AlirezaParsi/ferret-releases):** 999,999 coins in your games, gems, levels and speed too. Memory scanner and code injection.

---

<sub>Copyright 2026 AlirezaParsi, [Apache License 2.0](LICENSE). The name NextBoard and its logo are not part of the license. No connection with Google. Gboard is a trademark of Google LLC.</sub>
