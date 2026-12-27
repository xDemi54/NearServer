# NearServer — Architektura i Roadmapa

Dokument opisuje architekturę aplikacji oraz plan wdrożenia pozostałych modułów
względem specyfikacji LocalStream. Etap 1 (Fundament + Serwer) jest zaimplementowany;
etapy 2–5 są rozpisane z konkretnymi bibliotekami i decyzjami technicznymi.

---

## 1. Zasady architektoniczne

- **Stos:** Kotlin + Jetpack Compose, Material 3 (Material You), `minSdk 26`.
- **Warstwy:** `core` (modele + narzędzia bez zależności frameworkowych tam, gdzie się
  da) → `server` (silnik + usługa) → `ui` (Compose + ViewModel).
- **State management:** jedno źródło prawdy. Stan serwera żyje w obiekcie
  `ServerManager` jako `StateFlow<ServerState>`; UI tylko obserwuje i wysyła intencje.
  Dzięki temu serwer przeżywa rotację ekranu i śmierć Activity.
- **Cykl życia:** długotrwałe operacje sieciowe trzymane są w `StreamingService`
  (Foreground Service), nie w Activity.
- **Bezpieczeństwo dostępu:** serwer udostępnia wyłącznie pliki zarejestrowane w
  `MediaRegistry` pod losowym tokenem — brak path-traversal z poziomu sieci. Opcjonalny
  PIN (HTTP Basic) czytany per-żądanie.

## 2. Przepływ danych (Etap 1)

```
 UI (DashboardScreen)
   │  collectAsStateWithLifecycle
   ▼
 ServerManager.state : StateFlow<ServerState>
   ▲                         ▲
   │ start()/stop()          │ refreshStats()
 StreamingService ───────────┘
   │  tworzy / zatrzymuje
   ▼
 LocalStreamServer (NanoHTTPD)  ──serwuje──► klienci w LAN (przeglądarka / TV)
   │  czyta
   ▼
 MediaRegistry (token → File)
```

## 3. Modele danych (zaimplementowane)

| Model          | Rola |
|----------------|------|
| `FileModel`    | Wpis systemu plików (wideo/muzyka/zdjęcia/dokumenty/APK/archiwa), rozmiar, data, MIME, kategoria, opcjonalne MD5/SHA256. |
| `MediaStream`  | Odtwarzalny element: plik lokalny lub źródło zdalne (RTSP/HLS/URL), napisy, kodeki, bitrate, wymiary. |
| `NetworkDevice`| Urządzenie wykryte w sieci (Chromecast / Android TV / DLNA / AirPlay / konsola), host, port, możliwości. |
| `AdbCommand`   | Zapieczętowana hierarchia poleceń ADB (Connect/Pair/Shell/InstallApk/Launch/ForceStop/ClearCache/Key/InputText) + `RemoteKey`. |
| `ServerState`  | Obserwowalny stan serwera (running, host, port, klienci, PIN, baseUrl). |

---

## 4. Roadmapa modułów

### Etap 2 — Moduł A: Casting Engine + wbudowany odtwarzacz
- **Wbudowany player:** Media3 **ExoPlayer** (zależności już w `libs.versions.toml`:
  `media3-exoplayer`, `-hls`, `-rtsp`, `-ui`). Formaty MKV/MP4/AVI/WEBM/MP3/FLAC/AAC,
  strumienie RTSP/RTMP z kamer IP (RTMP przez dodatkowy extension/FFmpeg).
- **DLNA/UPnP server + renderer:** biblioteka **jUPnP** (następca Cling) do publikacji
  `ContentDirectory` i sterowania `AVTransport`. Rejestracja usługi `_dlna._tcp.`
  dołączy do istniejącego `NsdHelper`.
- **Chromecast / Google TV / Android TV:** **Google Cast SDK**
  (`com.google.android.gms:play-services-cast-framework`) — media z URL serwowanego
  przez `LocalStreamServer` + ścieżka napisów (VTT) jako osobny track.
- **AirPlay (Apple TV):** protokół zamknięty; realnie przez bibliotekę zewnętrzną
  lub pośrednika DLNA. Oznaczyć jako „best effort".
- **Napisy:** `.srt` → konwersja do `.vtt` serwowane pod `/subtitle/<token>`; muxing
  opcjonalny.
- **UI:** zakładka *Media & Cast* — galeria (MediaStore) + przycisk „Rzutuj", wybór
  urządzenia z listy `NetworkDevice`.

### Etap 3 — Moduł C: Pilot Smart TV + ADB over Wi-Fi
- **Transport ADB:** biblioteka **dadb** (`dev.mobile:dadb`) lub własna implementacja
  klienta ADB na socketach (handshake `CNXN`, uwierzytelnianie kluczem RSA, strumienie
  `OPEN/WRTE/OKAY`). `AdbCommand` jest już gotowym modelem poleceń.
- **Parowanie Android 11+:** flow kodu PIN (`adb pair host:port`) + mDNS typ
  `_adb-tls-pairing._tcp` do wykrycia portu parowania.
- **Instalacja APK:** `pm install` przez stream ADB (`InstallApk`), wsparcie
  `.apk/.apks/.xapk` (rozpakowanie split-APK przed instalacją).
- **Menedżer procesów TV:** `am force-stop`, `pm clear` (`ForceStop`, `ClearCache`).
- **Wirtualny pilot:** D-Pad / touchpad / klawiatura ekranowa → `input keyevent` /
  `input text` (kody w `RemoteKey`). Alternatywnie natywny protokół Android TV Remote v2.
- **UI:** zakładka *TV Control* — pilot + lista uruchomionych aplikacji.

### Etap 4 — Moduł B: Menedżer plików i zasobów
- **Dostęp do pamięci:** Storage Access Framework + `DocumentFile`; dla USB-OTG
  biblioteka **libaums** (odczyt FAT32/exFAT bez roota) lub SAF tree URI.
- **Operacje:** kopiuj/przenieś/zmień nazwę/usuń, multi-select, właściwości
  (MD5/SHA256 strumieniowo, kodek/bitrate z `MediaMetadataRetriever`).
- **Archiwa:** **zip4j** (ZIP, hasła), **junrar** (RAR), **commons-compress** (7z/tar/gz)
  — podgląd zawartości bez pełnego rozpakowania.
- **Menedżer aplikacji (Android):** `PackageManager` + kopiowanie `sourceDir` →
  backup `.apk`; instalacja przez `PackageInstaller`/intent.
- **UI:** zakładka *Pliki* — drzewo katalogów + kategorie (`MediaCategory`).

### Etap 5 — Dopracowanie i wydajność
- **Transkodowanie on-the-fly:** integracja **FFmpegKit** dla formatów nieobsługiwanych
  natywnie przez odbiorniki casta.
- **Foreground service:** dla długiego działania rozważyć typ `mediaPlayback` zamiast
  `dataSync` (limit czasu na Android 15) oraz prośbę o wyłączenie optymalizacji baterii.
- **Portowanie na desktop:** wydzielenie `core` + `server` do modułu KMP; UI docelowo
  Compose Multiplatform (Windows/macOS/Linux).
- **Testy:** testy jednostkowe parsera `Range`, `MediaRegistry`, klienta ADB.

---

## 5. Uprawnienia (Manifest)

| Uprawnienie | Po co |
|-------------|-------|
| `INTERNET`, `ACCESS_NETWORK_STATE`, `ACCESS_WIFI_STATE` | serwer + wykrywanie sieci |
| `CHANGE_WIFI_MULTICAST_STATE` | mDNS/NSD |
| `FOREGROUND_SERVICE`, `FOREGROUND_SERVICE_DATA_SYNC`, `WAKE_LOCK` | usługa w tle + locki |
| `POST_NOTIFICATIONS` | powiadomienie usługi (Android 13+) |
| `READ_MEDIA_*` / `READ_EXTERNAL_STORAGE` (≤32) | dostęp do mediów (moduł B/A) |

## 6. Decyzje otwarte do potwierdzenia

1. AirPlay — pełne wsparcie (biblioteka płatna/odwrócona inżynieria) czy „best effort" przez DLNA?
2. ADB — gotowa biblioteka `dadb` czy własny klient na socketach (więcej kontroli, więcej pracy)?
3. Konsole (PS/Xbox) — realne wsparcie to głównie DLNA (Media Server); czy to wystarcza?
4. Transkodowanie FFmpegKit zwiększa rozmiar APK o kilkadziesiąt MB — włączać warunkowo?
