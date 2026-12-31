# Building and changing NextBoard

What the module does is in the [README](README.md). This page is for whoever wants to build it, change it or see how it works.

A change is welcome as a pull request, a larger one better as an [issue](../../issues/new/choose) first. What you send in comes under the same Apache License 2.0.

## Build

On the phone, in Termux, with `openjdk-21`, `rust`, `d8`, `aapt2`, `apksigner`, `aapt`, `python` and `zip`, and Android's `android.jar` (API 36) at
`~/android-sdk/platforms/android-36/` or where `ANDROID_JAR` says. On a PC the way `.github/workflows/release.yml` does it.

    bash build.sh        # out/NextBoard.zip, the module
    bash build.sh dex    # out/deck.dex, only the panel
    bash build.sh zip    # only the module, without the test app

A new panel does not need a reboot: put `out/deck.dex` over `/data/adb/modules/nextboard/deck.dex` and stop Gboard, it starts again by itself. Only a change in `zygisk/` or `module/service.sh` needs the zip and a reboot.

## Test

On a rooted phone with Gboard. They run on a screen nobody sees, so the phone can be used meanwhile.

    (cd zygisk && cargo test)                               # what comes from the root half, also over a connection that never ends
    bash test/probe.sh                                      # the start code alone
    bash test/open.sh                                       # after it: does the panel get at all it needs on phones that hide more than yours
    su -c "sh $PWD/test/locked.sh"                          # Gboard started before the first unlock, in a user of its own
    su -c "bash $PWD/test/late.sh"                          # Gboard that came up without the panel starts once more
    su -c "bash test/settings.sh"                           # what the settings page has done as root, also backups, in folders of its own
    su -c "sh test/page.sh <folder>"                        # pictures of the settings page, and what it asks root for
    bash test/texts.sh                                      # clips that are huge or hard to draw, sums, dates, and texts copied out of a terminal
    su -c "sh test/stand.sh <folder>"                       # the whole panel in the test app: taps, symbols, the clip editor, how long it holds up
    su -c "sh test/stand.sh <folder> edit"                  # pulling the pointers in the clip editor, cut and paste there, the calculator and other newer things
    su -c "sh test/stand.sh <folder> finds"                 # links and numbers out of clips, Undo, short words, locked clips, words typed in the wrong language
    su -c "sh test/stand.sh <folder> fix"                   # Tidy, Fix and Cleaner with an AI that is only made up, the way through the versions
    su -c "sh test/stand.sh <folder> words de,ar"           # every page in these languages (without them in all), and which texts do not fit
    su -c "sh test/stand.sh <folder> demo"                  # no test, the pictures of the pages above, with texts made up for them
    su -c "sh test/stand.sh <folder> scan"                  # the page Scan, with its root half for the test app; the camera goes on for a second
    su -c "sh test/reads.sh"                                # only the readers for text and codes, on a picture with known content
    su -c "sh tools/until.sh <folder> test/steps/keys.sh"   # in the real Gboard, on a screen nobody sees

The last one puts the panel from `out/` into Gboard, waits for a moment when nobody touches the phone, and leaves pictures and a log in the folder. The other files in `test/steps` work the same way. `test/steps/clips.sh` puts test clips into Gboard's clip list; `test/clips.py gone` takes them out again, also after a run that did not end.

## Folders

* `java/`: the panel. `Start` finds Gboard's keyboard, `Gboard` is all we know of its window, `Deck` holds the pages, `Keys`, `Clips`, `Editor`, `Symbols`, `Styles`, `Emoji` and `Terminal` (suggestions in Termux) do the work, `Strip` is the row of what was found, `Sign` puts a sign in the middle by what is seen of it, `Back` is Android's Back in them, `Fonts` puts in own letters and emoji, `Settings` reads what the page wrote.
  For the page `Scan`: `Google` calls the readers in Play services, `Camera` is the camera's picture, `Root` asks the root half, and `See` is the answer. It runs as root, like `Backup`, which the settings page starts.
  `Sum` works out what stands before the cursor, `Result` shows it in the toolbar, and `Calc` is the page. `Moment` writes a date or a time in another language. `Fix` is the page that puts a text right: `Tidy` does it without anybody, `Ai` asks the provider the user chose, `Versions` keeps the way back. `Again` types the last words again in another language. `Parts` finds links and numbers in clips, `Lock` asks for the fingerprint.
* `zygisk/`: the small part that loads the panel into Gboard, in Rust.
* `symbols/groups.txt`: the groups of symbols, for the panel and the settings page. `symbols/fonts.txt`: the styles of the Fonts tab.
* `lang/`: the languages, a file for each. A new one: `python3 lang/make.py new` lists all texts, put them into `lang/<code>.txt` as "English | your text" and build. The build stops when a text is missing.
  English and Persian stand in the code itself.
* `module/`: what else is in the zip, `webroot` is the settings page, `service.sh` the root half: of the page Scan, and it starts Gboard once more when that came up without the panel.
* `art/`: the logo, the banner and the pictures of the front page. `module.yaml` is for the KernelSU store, `module/common/repo.yaml` for MMRL.
* `brand/`: the logo and the banner as vectors, and `draw.py` that makes them and the pictures of the readme in `art/show`. It says where the real pages in them come from. `theme.py` puts a picture of Gboard into the dark colors of the banner

## Release

What users read says what NextBoard does, not how. `python3 .github/public_text.py <version>` finds the plain cases.

1. Write the version's part of `changelog.md`, push.
2. Actions, release, Run workflow with the version and "publish" off: it builds, checks and keeps the zip under the run. Install that zip and try it.
3. The same again with "publish" on. A published version cannot be changed or used again, a mistake in it means the next one.

The version code is the commit count and 24. Root apps find the new version through `update.json`, the KernelSU store takes it by itself.
