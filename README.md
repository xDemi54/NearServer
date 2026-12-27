# NearServer

Local (LAN/Wi-Fi) media server, file manager, and Smart TV remote for Android.
Streaming engine codename: **LocalStream**. 100% offline — no cloud, no registration.

> **Status: Stage 1 / 5 — Foundation + Streaming Server.**
> This stage provides a working app skeleton and a fully functional HTTP streaming
> server module. The remaining modules (file manager, casting, remote + ADB) have
> their architecture and placeholder screens ready — see `ARCHITEKTURA.md` for the plan.

---

## What already works (Stage 1)

- **Built-in HTTP server** (NanoHTTPD) listening on `0.0.0.0:8080`.
- **`Range` header support** → `206 Partial Content` responses, enabling video/audio
  seeking without downloading the entire file. Streaming is backed by a positioned
  `FileChannel` — constant, low RAM usage even for 4K files > 30 GB.
- **Browser player** — `/` (list) and `/player?t=<token>` (HTML5
  `<video>/<audio>/<img>`). Another device on the network opens the address without installing the app.
- **QR code + IP address** on the Dashboard for quick connection.
- **mDNS/NSD advertising** as `_http._tcp.` (auto-discovery on the network).
- **Foreground Service** with notification, WifiLock, and WakeLock — the server survives
  system sleep / battery saving.
- **Optional PIN authentication** (HTTP Basic) blocking access from other devices.
- **Material You UI** (Material 3 + Dynamic Color + True Black mode for OLED),
  4-tab bottom navigation, reactive state via `StateFlow`.

## New in 1.6 — Polish and English

- **In-app language switcher**: language icon (🌐) in the top-right corner of the **Server** tab
  (Polski / English). The selection is saved and immediately refreshes the app and the active
  server notification.
- **Default language from Android settings**: if the system language is Polish (`pl`), the app
  launches in Polish; for all other languages, it defaults to English.
- **Full translation**: Server, Files, Receiving files, folder picker, and notifications screens
  (`values/` = EN, `values-pl/` = PL), server error messages, Office document preview,
  and the web UI for clients.
- **Storage icon fix**: SD card / USB detection based on the `StorageRoot.removable` flag
  instead of the text label.

## New in 1.5 — Receiving files

- **Files → "Receive files"** (above "Shared"): on/off toggle. Once enabled,
  a **"Upload files"** button appears on the web page (file picker or drag-and-drop,
  progress bar, sequential upload).
- **⋮ → Receiving files**: destination folder (default **Downloads** — `Download`,
  custom selection with ability to create a folder), **per-person limit** on/off with any
  number and KB/MB/GB unit (tracked per device IP address), a list of who uploaded how much,
  and a "Reset" button.
- **Executable blocking**: extension (APK, EXE, MSI, JAR, DEX, BAT, PS1,
  VBS, JS, SH, PY… — list in `UploadGuard.BLOCKED_EXTENSIONS`), content signature
  (MZ/PE, ELF, DEX, Mach-O, `#!`, .lnk), and ZIP archives that are APK/AAB/JAR. Filenames are
  sanitized (`../`, RLO/invisible characters, trailing dots), and files never overwrite
  existing ones (`name (1).ext`).
- Under the hood: `POST /upload?name=…` with raw body (streamed to disk, no
  multipart), `X-NearServer: 1` header (anti-CSRF), quota reservation before writing,
  `.nsupload-*.part` temp file, 200 MB free space buffer, MediaStore scan.
  `GET /upload/info` — status for the web page.

## Document preview in the web UI (1.5)

- **Word / Excel / PowerPoint / OpenDocument** (docx, xlsx, pptx, odt, ods, odp):
  on-device conversion (`OfficeConverter.kt`, zero external libraries — ZIP + XML) to HTML,
  `GET /doc/<token>`, displayed in a sandbox (CSP `sandbox`, scriptless iframe).
  Images embedded as `data:` (with limits), spreadsheets with sheet tabs and column numbering.
- **PDF**: browsers with a built-in reader (desktop) receive the original; phones
  receive pages rendered by Android (`PdfPreview.kt`, `PdfRenderer`):
  `GET /pdf/<token>/info`, `GET /pdf/<token>/<n>?w=<px>` (JPEG, lazy-loaded).
- **Text**: txt/log/json/xml/code → plain text, **Markdown** → formatted, **CSV/TSV** →
  table (recognizes `;` from Polish Excel), **RTF** → text (code page from file).
- Legacy .doc/.xls/.ppt — message with a "Download" button.

## Requirements

- **Android Studio** (Koala / 2024.1.1 or newer).
- **JDK 17**.
- **compileSdk 35**, `minSdk 26`, `targetSdk 35`.
- Device/emulator running Android 8.0+ to run (ADB features in later stages require Android TV 11+ on the TV side).

## How to build and run

1. Open the `NearServer` folder in Android Studio (**File → Open**).
2. On first open, Android Studio will download dependencies and **generate the missing
   `gradle/wrapper/gradle-wrapper.jar`** (or run `gradle wrapper` in the terminal
   if Gradle is installed). The `.jar` binary is not included in the sources.
3. Studio will create `local.properties` with the SDK path automatically.
4. Select the **app** configuration and click **Run** ▶.

### Quick server test

1. Launch the app → **Server** tab → **Start server**.
2. You will see the `http://192.168.x.x:8080` address and a QR code.
3. On a second device on the same Wi-Fi network, scan the QR code or enter the address in a browser.
4. (Sharing specific files from the gallery/manager is module B/A — here the server
   starts with an empty registry; see `MediaRegistry.share(...)`, which will be called
   from the Media module in the next stage. The `/health` endpoint already returns status.)

## Project structure (summary)