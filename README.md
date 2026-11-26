# Watch Notes — Offline Notes Sync for Xiaomi Watch S5

A Xiaomi Vela JS Quick App for the **Xiaomi Watch S5** (`480x480` round screen, `designWidth: 240`) paired with a lightweight **Android companion app** (built directly with Android SDK CLI tools, no Android Studio / Gradle needed) and an optional Python 3 server.

## How It Works

On the Xiaomi Watch S5, `@system.fetch` HTTP requests are proxied through **Mi Fitness** on the paired Android phone. Because the watch routes `127.0.0.1` to its own loopback interface, you point the watch to your phone's active **Wi-Fi IP** or **Mobile IP** shown inside the companion app.

- **Phone Companion App (`android-app/`)**:
  - Hosts a dual-stack HTTP/1.1 server (`NotesServerService`, port `8765`) inside an Android foreground service.
  - Displays the phone's active **Wi-Fi IP** and **Mobile IP**, last sync timestamp, a self-test button (`Test`), and a battery-optimization exemption banner.
  - Supports composing notes, pasting from clipboard, receiving shared text (`Share → Watch Notes`), optional **categories / tags** (`#tag`), **live search** + tag filter chips, **manual note ordering** (`↑` / `↓`, long-press `↑` to move to top, `Ordine` sort presets), undo delete, and a visual **Section Picker** (`SectionPickerDialog`) to pick or insert `# Section Title` headings.
- **Watch App (`src/`)**:
  - Caches synced notes offline in `@system.storage` (`saved_notes`), keeps full note bodies outside reactive state via `noteSession`, and lets you configure the server IP on-watch via the **`IP`** keypad (`192.168.1.100` placeholder preset + saved `Mobil` preset).
  - **Chunked Reader (`detail.ux`)**: Displays the full note title in a framed header card, splits long notes into `85`-line parts loaded in `24`-row batches, wraps text for the round display, and adds bottom overscroll spacing so final lines stay clear of the bezel.
  - **User-Chosen Sections (`☰` / `IDEI PRINCIPALE`)**: Jumps directly to sections marked with `#` on the phone (`scrollTo` smooth, including cross-part jumps).
  - **Display & Live Clock (`Aa` / long-press)**: Switch font size (`S` / `M` / `L`) and `Normal` / `Dim` mode (persisted on watch), or **long-press** while reading to show a fullscreen white-on-black live clock (`HH:MM` + date) without losing your reading position (**long-press** again to return).

## Project Structure

```text
.
├── src/                        # Vela JS Quick App (Xiaomi Watch S5)
│   ├── manifest.json           # com.custom.watchnotes, designWidth: 240
│   ├── common/noteSession.js   # Non-reactive handoff between list & detail pages
│   └── pages/
│       ├── index/index.ux      # Sync, offline cache, IP editor, notes list
│       └── detail/detail.ux    # Chunked reader, sections, Aa display menu, clock overlay
├── android-app/                # Native Android companion app (CLI SDK build)
│   ├── AndroidManifest.xml
│   ├── build.sh                # Builds & signs WatchNotesCompanion.apk
│   └── src/com/custom/watchnotes/companion/
│       ├── MainActivity.java
│       ├── NotesServerService.java
│       ├── NoteStore.java
│       └── SectionPickerDialog.java
└── phone-server/               # Optional Python 3 stdlib server & CLI helper
    ├── notes_server.py
    └── add_note.py
```

## Build & Install

### 1. Watch App (`.rpk`)
*(Optional)* Update `DEFAULT_HOST` in `src/pages/index/index.ux` or just enter your phone's IP directly on the watch using the **IP** button.

```bash
npm install
npm run build
# Output: dist/com.custom.watchnotes.debug.<version>.rpk
```
Sideload onto the Watch S5 via Mi Fitness's hidden `ThirdAppDebugFragment` (enter `com.custom.watchnotes` in `input package name`, tap `install third app`, and select the `.rpk`).

### 2. Android Companion App (`.apk`)
Requires `javac` and Android SDK `platforms` + `build-tools` (`aapt2`, `d8`, `zipalign`, `apksigner`):
```bash
cd android-app
./build.sh
# Output: build/WatchNotesCompanion.apk
```
Install on your phone via `adb install -r build/WatchNotesCompanion.apk` (with **Install via USB** enabled in Developer options) or copy the APK to your phone.

### 3. Optional Python Server (PC or Termux)
```bash
cd phone-server
python3 notes_server.py
python3 add_note.py "Shopping List" "Oat milk\nCoffee beans"
```

## Credits

Sideloading approach and Vela Quick App structure based on [oryonatan/xiaomi-band-development](https://github.com/oryonatan/xiaomi-band-development).
