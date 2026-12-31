# NextBoard changelog

## v1.0.17
### New page: Fix it
* **Tidy** repairs copied commands with broken lines (offline, no AI needed)
* **Fix** corrects your mistakes and adds nothing
* **Cleaner** makes your text ready to send
* Works in every app (including Termux with suggestions on, and Moonlight with safe text replacement), with support for saving multiple AI providers (Groq, Gemini, OpenRouter, OpenAI, Claude, or custom)

### Also new
* **Dates:** type a date or time and tap it in your other language and calendar
* **Scan:** copy button on every code, link, number or email it finds
* **Clipboard:** optional automatic duplicate removal, and short-word clips stay when cleaning up

### Fixed
* Improved boot reliability on ReZygisk and Direct Boot phones (reads exact announced size instead of waiting for EOF, waits for unlock and restarts cleanly)
* While the phone is locked, nobody can open your clips, Scan or Fix it
* Tapping "Write a report" many times no longer turns NextBoard off
* Undo always brings back the newest clip even after copying something else

## v1.0.16
### Clipboard
* **Only the link:** links, numbers and emails have a button on their clip. One tap pastes just that
* **Filters:** icons above the clips show only links, numbers, emails, pictures, pinned, short words or locked items
* **Short words:** name a clip addr, type addr in any app, and it is one tap away
* **Locked clips:** hidden until you use your fingerprint or PIN (included in backups too)
* **Undo:** a deleted clip can come back for a few seconds

### Typing
* **Wrong language?** Change it and tap once, your last words are typed again with the right letters
* **5/6** shows its result while you type, like other sums

### Look
* **First page:** your last clips and all tools in one place. Hold the button beside the microphone
* **Your own button:** a tap opens the PC keys as before, or pick any tool on the first page with the pencil icon
* **Your theme:** the pages match the background and key colors of your Gboard
* **Icons** for cut, copy, paste and undo on the Edit page

### More
* **10 new languages:** Turkish, Arabic, Russian, Spanish, Portuguese, Indonesian, Hindi, German, French and Chinese, including all custom app and spacebar cursor settings
* **About and Report a problem:** version and links at the top of the settings page, plus a diagnostic report file in Download under Backup

## v1.0.15
### New
* Merged upstream v1.0.6 features: inline Calculator above the letters (`12*8` shows `96` and `12*8=96`), a full Calculator page (`√ π × ÷ ^ ² ! %`, `sin`, `cos`, `tan`, `log`, `ln`, Persian and Arabic digits), NextBoard entry in Gboard's menu with all pages by name, automatic clip expiration after 1, 7, or 30 days, Edit page case toggle (`Aa`), start/end of text, `Del`, and Copy-all when nothing is selected
* New 5-tab settings page (Clipboard, Typing, Symbols, Look, Backup) with live keyboard previews and encrypted or plain Backup/Restore for clips, pictures, pins, settings (including custom app lists and spacebar cursor), and fonts
* Overhauled Clip Editor with cursor and selection pull pointers, slide-along-line cursor movement, inline Cut/Copy/Paste/Select all actions, and smoother cursor/selection editing
### Changed
* Spacebar cursor control now moves strictly with finger movement (linear relative velocity, no acceleration and no hold-to-drift): it moves only while your finger slides, reverses direction immediately, and stops the instant your finger stops

## v1.0.14
### New
* Endless hold-to-move cursor control on Gboard's spacebar: slide and hold left or right in terminals and remote apps (including Moonlight with or without smart keyboard) to move past buffer edges with distance-based speed, single-step fine control, and active modifier support (such as Ctrl for words and Shift for selection)
* Added a Spacebar cursor control option on the settings page (Off, Terminals and remote apps by default, or All apps)

## v1.0.13
### Fixed
* Held modifier keys are now released safely across threads and when the keyboard hides or switches fields
* Long clipboard pastes in terminals and Moonlight now stop immediately if you switch to another field, and all Moonlight modes use smooth chunked pasting
* Settings changes saved quickly in a row are always picked up immediately, and the `Select is Enter` label in settings now matches its terminal-only behavior

## v1.0.12
### Fixed
* `Ctrl+Space`, `Alt+Space`, `Win+Space`, and `Shift+Space` shortcuts now work from the keyboard instead of typing a plain space
* Shortcuts with Turkish keyboard letters (`ı`, `İ`, `ğ`, `ü`, `ş`, `ö`, `ç`) now trigger the matching computer key instead of typing text or triggering the wrong shortcut
* The Edit page `Select` button now keeps selecting text in Moonlight even when `Select as Enter` is enabled for terminals
* Modifier keys are now released cleanly in reverse order and no longer stick down when focus changes or keys repeat
* Faster, smoother clipboard pasting and forward-delete support in Moonlight, along with lower background overhead while typing and rotating the screen

## v1.0.11
### Fixed
* Improved startup reliability on busy reboots and alongside other keyboard modules (KeyFlux, GlassLayer, NexFusion)
* NextBoard now re-attaches automatically if Gboard rebuilds its window before the keyboard is first shown, and no longer conflicts with wrapped input connections

## v1.0.10
### Fixed
* The Keys button and panel now scale and stay aligned beside the microphone across keyboard sizes and resized floating keyboards
* NextBoard now waits until the phone is unlocked and other keyboard changes finish at startup, so Gboard no longer needs a force stop after reboot

## v1.0.9
### Fixed
* NextBoard now works in Gboard's floating keyboard mode too (both portrait and landscape, including Moonlight)

## v1.0.8
### Changed
* Updated module author metadata to `AlirezaParsi x bcrtvkcs`

## v1.0.7
### New
* Settings page now lets you pick installed apps or enter package prefixes (`com.example*`) to enable Terminal or Remote / PC typing mode for any app
* Settings page now lets you configure the PC keys interface per app: show the Keys button only in selected apps and/or open the Keys page automatically when the keyboard appears there
* Module update metadata now points to the `bcrtvkcs/NextBoard` fork, and README documents all fork additions

## v1.0.6
### New
* Word suggestions, correction, microphone, clipboard pasting, Edit page shortcuts and Select as Enter work in Moonlight and its forks too

## v1.0.5
### Fixed
* On some phones NextBoard was gone from Gboard after the update to 1.0.4. It is back, with everything you saved

## v1.0.4
### New
* Select all, Cut and Copy on the Edit page work in Termux too. After Select all the next key, clip or paste replaces the whole line, and a backspace empties it, also with several lines in Claude Code. Cut and Copy know what you typed since the last Enter, with suggestions in Termux turned on
* Ctrl+A can do the same in Termux. It is off, and the settings page tells you what changes before you turn it on
* Select on the Edit page can be Enter in Termux, for games and menus there. It is off too, turn it on in the settings page
### Fixed
* With suggestions in Termux turned on, the bar above the keyboard jumped up and down once whenever Termux opened

## v1.0.3
### Fixed
* In Termux nothing came when you tapped the text you just copied, above the letters. The Paste key on the Edit page and clips that Android pastes had the same problem
* In KernelSU and WebUI X the settings page could say that you should open it from your root manager, and saved nothing

## v1.0.2
### New look
* The menu is one switch with icons now, in the look of Gboard, and all of it is there without moving it. Hold an icon to see its name
* ABC, the way back to the letters, can be on the left too, for the left hand. It is on the settings page
* Icons for all, copy, paste and delete too when several clips are selected

### Fixed
* NextBoard was gone after switching to another keyboard and back, until Gboard or the phone started again

## v1.0.1
### Fixed
* The Clipboard button sometimes opened Gboard's own clipboard. It happened when the keyboard was in another language than the phone, and Text editing, Scan and the emoji button had the same problem
* Suggestions and corrections in Termux sometimes left wrong letters in the word
* Ctrl, Alt and Win work with the letters of more layouts: Arabic, Russian, Ukrainian, Belarusian, Hebrew, Greek, Georgian, Thai and Korean. Before it was only Latin and Persian
* The emoji button in fields that refuse emoji works with the Russian layout too

## v1.0.0
The first public version. NextBoard puts into your Gboard what it is missing, and Gboard keeps its look, languages and updates.

### Clipboard
* Keeps every text and picture you copy, without a limit or with the one you choose. New screenshots too, if you like
* Search in all the texts, pin the ones you need, edit them right there
* Hold a clip to select several, then copy, paste or delete them together
* A tapped clip is typed, so it works in apps that do not allow pasting. Android's own paste is a switch away

### Keys and editing
* A button beside the microphone opens Esc, Tab, Ctrl, Alt, Shift, Win, Home, End, PgUp, PgDn, arrows and F1 to F12
* Ctrl, Alt and the others work together with Gboard's own letters
* Word suggestions in Termux, with or without correction. Switch them on in the settings
* A page to select, cut, copy, paste, undo and move by word or by line

### Scan
* Finds QR codes, barcodes and text, and types the one you tap
* Reads from the camera, a picture, the screen in front of you, or the app you were in before
* Small and dense codes in a picture are read too

### Symbols, fonts and emoji
* Every symbol your phone can draw, coding and math first, with a search by name
* 58 text fonts that everyone can see, with own styles for Persian and Arabic
* Emoji also in the fields where Gboard refuses them
* Any font and any emoji set of yours for the whole keyboard
