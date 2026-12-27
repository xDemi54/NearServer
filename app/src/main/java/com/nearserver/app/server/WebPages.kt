package com.nearserver.app.server

import com.nearserver.app.core.model.MediaCategory
import com.nearserver.app.core.util.Lang

/**
 * HTML served to browser clients. The look mirrors the Linux/desktop port of NearServer:
 * a dark (mint-accent) file manager — sticky header, toolbar (search, sort, sort dir,
 * list/grid), breadcrumbs, rows (checkbox + coloured category icon + name + size + date +
 * ⋮ menu) and a full-screen viewer. Adapted to the Android server's model: the top level
 * shows category folders (Zdjęcia/Filmy/Dźwięki/Dokumenty/Inne); opening one lists its
 * shared files. Read-only actions only (open / download / copy link).
 */
object WebPages {

    /** App icon, also served as the browser favicon. */
    val FAVICON_SVG: String = """
        <svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 512 512" width="512" height="512">
          <rect width="512" height="512" rx="115" fill="#000000"/>
          <rect x="156" y="86" width="200" height="340" rx="36" fill="none" stroke="#FFFFFF" stroke-width="20"/>
          <circle cx="256" cy="118" r="6" fill="#FFFFFF"/>
          <line x1="196" y1="155" x2="316" y2="155" stroke="#FFFFFF" stroke-width="16" stroke-linecap="round"/>
          <line x1="196" y1="190" x2="316" y2="190" stroke="#FFFFFF" stroke-width="16" stroke-linecap="round"/>
          <circle cx="256" cy="295" r="54" fill="#000000" stroke="#FFFFFF" stroke-width="16"/>
          <path d="M 236 315 L 276 275" stroke="#FFFFFF" stroke-width="14" stroke-linecap="round"/>
          <path d="M 250 275 H 276 V 301" fill="none" stroke="#FFFFFF" stroke-width="14" stroke-linecap="round" stroke-linejoin="round"/>
        </svg>
    """.trimIndent()

    private const val STYLE = """
        :root{
          --bg:#0f1214;--surface:#171b1e;--surface2:#1f2428;--line:#2a3136;--text:#e7ecef;--muted:#8b979f;
          --accent:#4fd1b5;--accent-ink:#06231d;--danger:#ff6b6b;--warn:#f5b84a;--radius:14px;
          --shadow:0 8px 30px rgba(0,0,0,.35);
          font-family:system-ui,-apple-system,"Segoe UI",Roboto,Ubuntu,sans-serif;color-scheme:dark;
        }
        @media (prefers-color-scheme:light){:root{
          --bg:#f4f6f7;--surface:#fff;--surface2:#eef1f3;--line:#dde3e7;--text:#152026;--muted:#5f6d75;
          --accent:#0e8f75;--accent-ink:#fff;--shadow:0 8px 30px rgba(20,40,50,.12);color-scheme:light}}
        *{box-sizing:border-box}
        html,body{margin:0;background:var(--bg);color:var(--text)}
        body{min-height:100vh;font-size:15px;line-height:1.4}
        button,input,select{font:inherit;color:inherit}
        a{color:var(--accent)}
        .muted{color:var(--muted)}
        .hidden{display:none!important}
        header{position:sticky;top:0;z-index:20;background:color-mix(in srgb,var(--bg) 88%,transparent);
          backdrop-filter:blur(10px);border-bottom:1px solid var(--line)}
        .bar{display:flex;align-items:center;gap:10px;padding:10px 16px;max-width:1200px;margin:0 auto}
        .brand{display:flex;align-items:center;gap:8px;font-weight:700;letter-spacing:.2px;white-space:nowrap}
        .brand img{width:26px;height:26px}
        .brand small{color:var(--muted);font-weight:500}
        .spacer{margin-left:auto}
        .tab-logout{display:inline-flex;align-items:center;gap:6px;border:0;background:none;padding:6px 12px;
          border-radius:999px;cursor:pointer;color:var(--danger);font-weight:600;text-decoration:none}
        .tab-logout:hover{background:color-mix(in srgb,var(--danger) 16%,transparent)}
        .tab-logout .i{width:17px;height:17px}
        main{max-width:1200px;margin:0 auto;padding:14px 16px 90px}
        .btn{display:inline-flex;align-items:center;gap:6px;border:1px solid var(--line);background:var(--surface);
          padding:8px 12px;border-radius:10px;cursor:pointer;white-space:nowrap;text-decoration:none;color:var(--text)}
        .btn:hover{border-color:var(--accent)}
        .btn.primary{background:var(--accent);color:var(--accent-ink);border-color:transparent;font-weight:600}
        .btn.danger{color:var(--danger)}
        .btn.icon{padding:8px}
        input[type=text],input[type=password],input[type=search],select{background:var(--surface);
          border:1px solid var(--line);border-radius:10px;padding:8px 12px;outline:none;min-width:0;color:var(--text)}
        input:focus,select:focus{border-color:var(--accent)}
        svg.i{width:18px;height:18px;flex:none;fill:none;stroke:currentColor;stroke-width:2;stroke-linecap:round;stroke-linejoin:round}
        .toolbar{display:flex;flex-wrap:wrap;gap:8px;align-items:center;margin-bottom:10px}
        .toolbar .grow{flex:1 1 200px}
        .roots{display:flex;gap:6px;flex-wrap:wrap}
        .chip{border:1px solid var(--line);background:var(--surface);padding:6px 12px;border-radius:999px;cursor:pointer;font-size:14px;color:var(--text)}
        .chip.on{border-color:var(--accent);color:var(--accent)}
        .crumbs{display:flex;flex-wrap:wrap;align-items:center;gap:2px;font-size:14px;color:var(--muted);margin:4px 0 10px}
        .crumbs a{color:var(--text);text-decoration:none;padding:2px 6px;border-radius:6px;cursor:pointer}
        .crumbs a:hover{background:var(--surface2)}
        .selbar{position:sticky;top:58px;z-index:10;display:flex;gap:8px;align-items:center;flex-wrap:wrap;
          background:var(--surface2);border:1px solid var(--line);border-radius:var(--radius);padding:8px 10px;margin-bottom:10px}
        .list{background:var(--surface);border:1px solid var(--line);border-radius:var(--radius);overflow:hidden}
        .row{display:grid;grid-template-columns:28px 44px 1fr auto auto 36px;align-items:center;gap:10px;
          padding:8px 12px;border-bottom:1px solid var(--line);cursor:pointer}
        .row:last-child{border-bottom:0}
        .row:hover{background:var(--surface2)}
        .row.sel{background:color-mix(in srgb,var(--accent) 14%,transparent)}
        .row .name{min-width:0}
        .row .nm{display:block;overflow:hidden;text-overflow:ellipsis;white-space:nowrap}
        .m-only{display:none!important}
        .row .sub{display:block;color:var(--muted);font-size:12px;overflow:hidden;text-overflow:ellipsis;white-space:nowrap}
        .row .meta{color:var(--muted);font-size:13px;text-align:right;white-space:nowrap}
        .row .more{border:0;background:none;color:var(--muted);display:grid;place-items:center;padding:6px;border-radius:8px}
        .row .more:hover{color:var(--accent);background:var(--surface2)}
        .ico{width:44px;height:44px;border-radius:10px;display:grid;place-items:center;background:var(--surface2);overflow:hidden;position:relative}
        img.th{position:absolute;inset:0;width:100%;height:100%;object-fit:cover}
        .ico.folder,.thumb .folder{color:#f5c451}.ico.video,.thumb .video{color:#ff8a65}
        .ico.audio,.thumb .audio{color:#ba8cff}.ico.image,.thumb .image{color:#4fc3f7}
        .ico.document,.thumb .document{color:#9ccc65}.ico.archive,.thumb .archive{color:#ffb74d}
        .ico.apk,.thumb .apk{color:#81c784}.ico.other,.thumb .other{color:var(--muted)}
        input[type=checkbox]{width:18px;height:18px;accent-color:var(--accent)}
        .grid{display:grid;grid-template-columns:repeat(auto-fill,minmax(150px,1fr));gap:10px}
        .card{background:var(--surface);border:1px solid var(--line);border-radius:var(--radius);overflow:hidden;cursor:pointer;position:relative}
        .card.sel{outline:2px solid var(--accent)}
        .card .thumb{aspect-ratio:4/3;display:grid;place-items:center;background:var(--surface2);position:relative;overflow:hidden}
        .card .thumb img{width:100%;height:100%;object-fit:cover}
        .card .thumb svg{width:42px;height:42px}
        .card .cap{padding:8px 10px;font-size:13px;white-space:nowrap;overflow:hidden;text-overflow:ellipsis}
        .card input{position:absolute;top:8px;left:8px;z-index:2}
        .empty{padding:50px 20px;text-align:center;color:var(--muted)}
        .menu{position:fixed;z-index:60;background:var(--surface);border:1px solid var(--line);border-radius:12px;
          box-shadow:var(--shadow);padding:6px;min-width:200px}
        .menu button{display:flex;gap:10px;align-items:center;width:100%;border:0;background:none;padding:9px 10px;
          border-radius:8px;cursor:pointer;text-align:left;color:var(--text)}
        .menu button:hover{background:var(--surface2)}
        .menu-backdrop{position:fixed;inset:0;z-index:59;background:rgba(0,0,0,.45)}
        .menu.sheet{left:0;right:0;bottom:0;top:auto;min-width:0;border-radius:20px 20px 0 0;border-bottom:0;
          padding:8px 10px calc(14px + env(safe-area-inset-bottom));max-height:80vh;overflow:auto}
        .menu.sheet button{padding:14px 12px;font-size:16px;gap:14px}
        .viewer{position:fixed;inset:0;z-index:80;background:#000;display:flex;flex-direction:column}
        .viewer .vbar{display:flex;gap:8px;align-items:center;padding:10px 12px;color:#fff;background:rgba(0,0,0,.6);flex-wrap:wrap}
        .viewer .vbar .t{flex:1;min-width:0;overflow:hidden;text-overflow:ellipsis;white-space:nowrap;text-align:center}
        .viewer .vact{display:flex;gap:8px;align-items:center}
        .viewer .vbar .btn{background:rgba(255,255,255,.08);border-color:rgba(255,255,255,.15);color:#fff}
        .viewer .stage{flex:1 1 auto;min-height:0;position:relative;overflow:hidden;display:grid;place-items:center}
        .viewer .stage>img,.viewer .stage>video{position:absolute;inset:0;width:100%;height:100%;object-fit:contain}
        .viewer audio{width:min(600px,92vw)}
        .doc-msg{display:flex;flex-direction:column;gap:12px;align-items:center;justify-content:center;text-align:center;color:#fff;padding:24px}
        .doc-msg svg{width:54px;height:54px;opacity:.8}
        .viewer .stage.doc{display:block;background:var(--bg)}
        .stage.doc .doc-msg{position:absolute;inset:0;color:var(--text)}
        .docframe{position:absolute;inset:0;width:100%;height:100%;border:0;background:#fff}
        .doc-scroll{position:absolute;inset:0;overflow:auto;-webkit-overflow-scrolling:touch}
        .doc-text{margin:0;padding:18px;color:var(--text);white-space:pre-wrap;word-break:break-word;
          font:13px/1.55 ui-monospace,SFMono-Regular,Menlo,Consolas,monospace}
        .doc-md{max-width:820px;margin:0 auto;padding:22px 18px 60px;color:var(--text);line-height:1.6;overflow-wrap:anywhere}
        .doc-md h1,.doc-md h2,.doc-md h3,.doc-md h4{line-height:1.3;margin:1.1em 0 .4em}
        .doc-md code{background:var(--surface2);padding:1px 5px;border-radius:5px;font-family:ui-monospace,monospace;font-size:.92em}
        .doc-md pre.code{background:var(--surface2);padding:12px;border-radius:10px;overflow:auto;white-space:pre}
        .doc-md blockquote{margin:.6em 0;padding:2px 14px;border-left:3px solid var(--accent);color:var(--muted)}
        .doc-md hr{border:0;border-top:1px solid var(--line);margin:1.2em 0}
        .doc-md ul{padding-left:1.3em}
        .doc-table{border-collapse:collapse;margin:14px;color:var(--text);font-size:14px}
        .doc-table td,.doc-table th{border:1px solid var(--line);padding:5px 9px;text-align:left;white-space:nowrap}
        .doc-table th{background:var(--surface2);position:sticky;top:0}
        .pdfpages{display:flex;flex-direction:column;align-items:center;gap:12px;padding:12px 8px 40px}
        .pdfpages img{width:min(100%,1000px);height:auto;background:#fff;border-radius:4px;box-shadow:0 2px 12px rgba(0,0,0,.35)}
        .pdfpages .pn{color:var(--muted);font-size:12px;margin-top:-6px}
        .center{min-height:100vh;display:grid;place-items:center;padding:16px}
        .panel{background:var(--surface);border:1px solid var(--line);border-radius:var(--radius);padding:20px}
        .login{width:min(360px,100%);text-align:center}
        .login img{width:64px;height:64px}
        .login input{width:100%;margin:14px 0 10px;padding:12px;font-size:16px}
        .login .btn{width:100%;justify-content:center;padding:12px}
        .err{color:var(--danger);min-height:20px;margin-top:10px}
        .share{width:min(900px,100%);margin:14px auto}
        .share #media img,.share #media video{width:100%;max-height:72vh;border-radius:12px;background:#000;object-fit:contain}
        .share audio{width:100%}
        .toast{position:fixed;left:50%;bottom:20px;transform:translateX(-50%);z-index:90;background:var(--text);color:var(--bg);
          padding:10px 16px;border-radius:12px;box-shadow:var(--shadow)}
        .spinner{width:44px;height:44px;border-radius:50%;margin:0 auto;border:4px solid var(--line);border-top-color:var(--accent);animation:spin 1s linear infinite}
        @keyframes spin{to{transform:rotate(360deg)}}
        @media (max-width:640px){
          .brand small{display:none}
          .tab-logout .lt{display:none}
          .bar{padding:8px 12px}
          main{padding:10px 12px 90px}
          .toolbar .grow{flex:1 1 100%;order:-1}
          .selbar{top:54px}
          .row{grid-template-columns:24px 40px 1fr 32px;gap:8px}
          .row .meta{display:none}
          .m-only{display:block!important}
          .ico{width:40px;height:40px}
          .grid{grid-template-columns:repeat(auto-fill,minmax(120px,1fr))}
        }
        .hbtns{display:flex;align-items:center;gap:8px}
        .upbtn{padding:6px 12px}
        .upwrap{position:fixed;inset:0;z-index:70;background:rgba(0,0,0,.55);display:grid;place-items:center;padding:16px}
        .uppanel{width:min(560px,100%);max-height:90vh;overflow:auto;display:flex;flex-direction:column;gap:12px}
        .uphead{display:flex;align-items:center;gap:8px}
        .uphead b{font-size:17px}
        .drop{display:flex;flex-direction:column;align-items:center;gap:6px;border:2px dashed var(--line);border-radius:var(--radius);
          padding:26px 16px;text-align:center;cursor:pointer;color:var(--muted)}
        .drop:hover,.drop.over{border-color:var(--accent);color:var(--accent);background:color-mix(in srgb,var(--accent) 8%,transparent)}
        .drop svg.i{width:34px;height:34px}
        .drop b{color:var(--text)}
        .upitem{display:grid;grid-template-columns:1fr auto;gap:4px 10px;padding:8px 0;border-bottom:1px solid var(--line);font-size:14px}
        .upitem:last-child{border-bottom:0}
        .upitem .nm{overflow:hidden;text-overflow:ellipsis;white-space:nowrap}
        .upitem .st{color:var(--muted);text-align:right}
        .upitem .st.ok{color:var(--accent)}
        .upitem .st.bad{color:var(--danger)}
        .prog{grid-column:1/-1;height:6px;background:var(--surface2);border-radius:99px;overflow:hidden}
        .prog>i{display:block;height:100%;width:0;background:var(--accent);transition:width .15s}
        @media (max-width:640px){
          .upbtn .lt{display:none}
          .upitem .st{grid-column:1/-1;text-align:left;font-size:13px}
          .upwrap{place-items:end center;padding:0}
          .uppanel{width:100%;border-radius:20px 20px 0 0;border-bottom:0;padding-bottom:calc(20px + env(safe-area-inset-bottom))}
        }
    """

    private const val UPLOAD_SVG =
        """<svg class="i" viewBox="0 0 24 24"><path d="M12 16V4M7 9l5-5 5 5"/><path d="M4 16v3a2 2 0 0 0 2 2h12a2 2 0 0 0 2-2v-3"/></svg>"""

    private const val CLOSE_SVG =
        """<svg class="i" viewBox="0 0 24 24"><path d="M18 6 6 18M6 6l12 12"/></svg>"""

    private const val LOGOUT_SVG =
        """<svg class="i" viewBox="0 0 24 24"><path d="M9 21H5a2 2 0 0 1-2-2V5a2 2 0 0 1 2-2h4"/><path d="M16 17l5-5-5-5M21 12H9"/></svg>"""

    fun loginPage(pinRequired: Boolean, error: String?): String {
        val nickHint = if (pinRequired) {
            Lang.tr("(wymagane)", "(required)")
        } else {
            Lang.tr("(opcjonalnie)", "(optional)")
        }
        val pinField = if (pinRequired) {
            """<input name="pin" type="password" inputmode="numeric" placeholder="PIN" autocomplete="current-password"/>"""
        } else {
            ""
        }
        val errorHtml = if (error != null) """<div class="err">${escape(error)}</div>""" else ""
        return page(Lang.tr("Logowanie", "Sign in"), """
            <div class="center">
              <form class="login panel" method="post" action="/login">
                <img src="/favicon.svg" alt=""/>
                <h2 style="margin:8px 0 2px">NearServer</h2>
                <div class="muted">${Lang.tr("Podaj dane, aby otworzyć pliki", "Enter your details to open files")}</div>
                <input name="nick" placeholder="${escape(Lang.tr("Twoja nazwa", "Your name"))} $nickHint" autofocus autocomplete="off"/>
                $pinField
                $errorHtml
                <button class="btn primary" type="submit">${Lang.tr("Zaloguj", "Sign in")}</button>
              </form>
            </div>
        """)
    }

    private fun webStringsJs(): String {
        fun kv(k: String, pl: String, en: String) = """"$k":"${jsonEscape(Lang.tr(pl, en))}""""
        return "var T={" + listOf(
            """"locale":"${Lang.code}"""",
            kv("catImage", "Zdjęcia", "Photos"),
            kv("catVideo", "Filmy", "Videos"),
            kv("catAudio", "Dźwięki", "Audio"),
            kv("catDocument", "Dokumenty", "Documents"),
            kv("catOther", "Inne", "Other"),
            kv("fileOne", "plik", "file"),
            kv("fileFew", "pliki", "files"),
            kv("fileMany", "plików", "files"),
            kv("more", "Więcej", "More"),
            kv("shared", "Udostępnione", "Shared"),
            kv("nothingFound", "Nic nie znaleziono.", "Nothing found."),
            kv("emptyFolder", "Brak plików w tym folderze.", "No files in this folder."),
            kv("loadingPreview", "Wczytywanie podglądu…", "Loading preview…"),
            kv("legacyOffice", "Stare formaty Office (.doc, .xls, .ppt) nie mają podglądu.<br>Pobierz plik, aby go otworzyć.", "Legacy Office formats (.doc, .xls, .ppt) have no preview.<br>Download the file to open it."),
            kv("noPreview", "Podgląd niedostępny dla tego pliku.<br>Pobierz, aby otworzyć.", "Preview is not available for this file.<br>Download to open it."),
            kv("back", "Wstecz", "Back"),
            kv("download", "Pobierz", "Download"),
            kv("downloadFile", "Pobierz plik", "Download file"),
            kv("previewFailed", "Nie udało się wyświetlić pliku.", "Could not display the file."),
            kv("errorPrefix", "Błąd", "Error"),
            kv("fileTooLarge", "Plik jest duży – pobierz go, aby otworzyć.", "This file is large — download it to open."),
            kv("pdfFailed", "Nie udało się otworzyć PDF.", "Could not open PDF."),
            kv("pageWord", "Strona", "Page"),
            kv("selectedPrefix", "Zaznaczono: ", "Selected: "),
            kv("open", "Otwórz", "Open"),
            kv("openFolder", "Otwórz folder", "Open folder"),
            kv("copyLink", "Kopiuj link", "Copy link"),
            kv("linkCopied", "Skopiowano link", "Link copied"),
            kv("accessDeniedTitle", "BRAK DOSTĘPU", "ACCESS DENIED"),
            kv("accessRevoked", "Właściciel serwera odebrał ci dostęp.", "The server owner revoked your access."),
            kv("upDisabled", "Właściciel serwera wyłączył przyjmowanie plików.", "The server owner has disabled file receiving."),
            kv("upUnlimited", "Bez limitu rozmiaru.", "No size limit."),
            kv("upLimitPrefix", "Limit na osobę: ", "Limit per person: "),
            kv("upRemaining", " · pozostało: ", " · remaining: "),
            kv("upRejectedExec", "Odrzucony: plik wykonywalny", "Rejected: executable file"),
            kv("upQueued", "W kolejce", "Queued"),
            kv("upOverLimit", "Przekracza limit (pozostało ", "Exceeds limit (remaining "),
            kv("upSent", "Wysłano", "Uploaded"),
            kv("upSentAs", "Wysłano jako ", "Uploaded as "),
            kv("upConnBroken", "Połączenie przerwane (plik odrzucony lub błąd sieci)", "Connection interrupted (file rejected or network error)"),
        ).joinToString(",") + "};"
    }

    fun landingPage(items: List<SharedItem>): String {
        val json = items.joinToString(",", "[", "]") { item ->
            val size = runCatching { item.file.length() }.getOrDefault(0L)
            val date = runCatching { item.file.lastModified() }.getOrDefault(0L)
            """{"t":"${item.token}","n":"${jsonEscape(item.title)}","c":"${item.category.name}","s":$size,"d":$date}"""
        }
        val uploadLabel = Lang.tr("Wyślij pliki na telefon", "Upload files to phone")
        val uploadBtn = Lang.tr("Wyślij pliki", "Upload files")
        val logoutLabel = Lang.tr("Wyloguj", "Log out")
        return page("NearServer", """
            <header><div class="bar">
              <div class="brand"><img src="/favicon.svg" alt=""><span>NearServer</span> <small>${Lang.tr("media lokalne", "local media")}</small></div>
              <div class="hbtns spacer">
                <button class="btn primary upbtn hidden" id="upbtn" title="$uploadLabel">$UPLOAD_SVG<span class="lt">$uploadBtn</span></button>
                <a class="tab-logout" href="/logout" title="$logoutLabel">$LOGOUT_SVG<span class="lt">$logoutLabel</span></a>
              </div>
            </div></header>
            <main>
              <div class="toolbar">
                <div class="roots" id="roots"></div>
                <input type="search" class="grow" id="q" placeholder="${Lang.tr("Szukaj w tym folderze…", "Search in this folder…")}" autocomplete="off"/>
                <select id="sort" title="${Lang.tr("Sortowanie", "Sort by")}">
                  <option value="name">${Lang.tr("Nazwa", "Name")}</option>
                  <option value="mtime">${Lang.tr("Data", "Date")}</option>
                  <option value="size">${Lang.tr("Rozmiar", "Size")}</option>
                  <option value="cat">${Lang.tr("Typ", "Type")}</option>
                </select>
                <button class="btn icon" id="sortdir" title="${Lang.tr("Kolejność", "Sort order")}"></button>
                <button class="btn icon" id="view" title="${Lang.tr("Widok listy / siatki", "List / grid view")}"></button>
              </div>
              <div class="crumbs" id="crumbs"></div>
              <div class="selbar hidden" id="selbar">
                <b id="selcount"></b>
                <button class="btn" id="seldl">${Lang.tr("Pobierz", "Download")}</button>
                <button class="btn" id="selclear" style="margin-left:auto">${Lang.tr("Odznacz", "Clear")}</button>
              </div>
              <div id="listing"></div>
            </main>
            <div class="upwrap hidden" id="upwrap"><div class="panel uppanel">
              <div class="uphead"><b>$uploadLabel</b>
                <button class="btn icon spacer" id="upclose" title="${Lang.tr("Zamknij", "Close")}">$CLOSE_SVG</button></div>
              <div class="muted" id="upinfo"></div>
              <label class="drop" id="drop">
                <input type="file" id="upfile" multiple hidden/>
                $UPLOAD_SVG
                <div>${Lang.tr("<b>Wybierz pliki</b> lub upuść je tutaj", "<b>Choose files</b> or drop them here")}</div>
                <div style="font-size:13px">${Lang.tr("Pliki wykonywalne (np. APK, EXE, skrypty) są odrzucane.", "Executable files (e.g. APK, EXE, scripts) are rejected.")}</div>
              </label>
              <div id="uplist"></div>
            </div></div>
            <script type="application/json" id="data">$json</script>
            <script>${webStringsJs()}
            $LANDING_JS
            $UPLOAD_JS</script>
        """)
    }

    fun playerPage(item: SharedItem): String {
        val streamUrl = "/stream/${item.token}"
        val media = when (item.category) {
            MediaCategory.AUDIO -> """<audio controls autoplay src="$streamUrl"></audio>"""
            MediaCategory.IMAGE -> """<img src="$streamUrl" alt="${escape(item.title)}"/>"""
            MediaCategory.VIDEO -> """<video controls autoplay playsinline src="$streamUrl"></video>"""
            else -> """<div class="muted">${Lang.tr("Podgląd niedostępny dla tego typu pliku. Użyj przycisku poniżej, aby pobrać.", "Preview is not available for this file type. Use the button below to download.")}</div>"""
        }
        return page(item.title, """
            <header><div class="bar">
              <div class="brand"><img src="/favicon.svg" alt=""><span>NearServer</span></div>
              <a class="btn spacer" href="/">${Lang.tr("Wszystkie pliki", "All files")}</a>
            </div></header>
            <main>
              <div class="share panel">
                <div style="font-weight:600;margin-bottom:10px">${escape(item.title)}</div>
                <div id="media">$media</div>
                <div style="margin-top:14px">
                  <a class="btn primary" href="$streamUrl?dl=1" download="${escape(item.title)}">${Lang.tr("Pobierz", "Download")}</a>
                </div>
              </div>
            </main>
        """)
    }

    fun notFound(): String =
        page("404", """<div class="center"><div class="panel login"><h2>${Lang.tr("404 — nie znaleziono", "404 — not found")}</h2></div></div>""")

    fun waitPage(): String {
        val waitI18n = "var WT={" +
            """"deniedT":"${jsonEscape(Lang.tr("Dostęp odrzucony", "Access denied"))}",""" +
            """"deniedS":"${jsonEscape(Lang.tr("Właściciel odrzucił Twoje urządzenie.", "The owner denied your device."))}",""" +
            """"blockedT":"${jsonEscape(Lang.tr("Urządzenie zablokowane", "Device blocked"))}",""" +
            """"blockedS":"${jsonEscape(Lang.tr("To urządzenie nie ma dostępu do serwera.", "This device does not have access to the server."))}"""" +
            "};"
        return page(Lang.tr("Oczekiwanie", "Waiting"), """
            <div class="center"><div class="panel login" id="waitbox">
              <div class="spinner"></div>
              <h2 style="margin:16px 0 4px">${Lang.tr("Oczekiwanie na zatwierdzenie…", "Waiting for approval…")}</h2>
              <div class="muted">${Lang.tr("Właściciel serwera musi zaakceptować Twoje urządzenie w aplikacji.", "The server owner must approve your device in the app.")}</div>
            </div></div>
            <script>$waitI18n
            $WAIT_JS</script>
        """)
    }

    fun blockedPage(): String = page(Lang.tr("Zablokowano", "Blocked"), """
        <div class="center"><div class="panel login">
          <h2 style="margin:0 0 6px">${Lang.tr("Urządzenie zablokowane", "Device blocked")}</h2>
          <div class="muted">${Lang.tr("To urządzenie nie ma dostępu do tego serwera.", "This device does not have access to this server.")}</div>
        </div></div>
    """)

    /** Polls /await until the session is approved, denied, or blocked. No '$'. */
    private val WAIT_JS = """
        function show(t,s){
          document.getElementById('waitbox').innerHTML =
            '<h2 style="margin:0 0 4px">'+t+'</h2><div class="muted">'+s+'</div>';
        }
        function poll(){
          fetch('/await', {cache:'no-store'}).then(function(r){ return r.json(); }).then(function(d){
            if(d.status==='active'){ location.href='/'; return; }
            if(d.status==='denied'){ show(WT.deniedT, WT.deniedS); return; }
            if(d.status==='blocked'){ show(WT.blockedT, WT.blockedS); return; }
            if(d.status==='none'){ location.href='/login'; return; }
            setTimeout(poll, 2000);
          }).catch(function(){ setTimeout(poll, 3000); });
        }
        poll();
    """.trimIndent()

    /**
     * Client file manager, styled like the Linux port. Top level = category folders;
     * opening one lists its files. List/grid, sort, search, multi-select download, a ⋮
     * menu, and a full-screen viewer. History-API navigation. No '$'.
     */
    private val LANDING_JS = """
        var DATA = JSON.parse(document.getElementById('data').textContent);
        var CATS = [
          {k:'IMAGE', n:T.catImage},
          {k:'VIDEO', n:T.catVideo},
          {k:'AUDIO', n:T.catAudio},
          {k:'DOCUMENT', n:T.catDocument},
          {k:'OTHER', n:T.catOther}
        ];
        var IC = {
          folder:'<path d="M3 7a2 2 0 0 1 2-2h4l2 2h8a2 2 0 0 1 2 2v8a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2z"/>',
          video:'<rect x="3" y="5" width="14" height="14" rx="2"/><path d="m17 10 4-2v8l-4-2"/>',
          audio:'<path d="M9 18V5l12-2v13"/><circle cx="6" cy="18" r="3"/><circle cx="18" cy="16" r="3"/>',
          image:'<rect x="3" y="3" width="18" height="18" rx="2"/><circle cx="9" cy="9" r="2"/><path d="m21 15-5-5L5 21"/>',
          document:'<path d="M14 3H6a2 2 0 0 0-2 2v14a2 2 0 0 0 2 2h12a2 2 0 0 0 2-2V9z"/><path d="M14 3v6h6M8 13h8M8 17h6"/>',
          archive:'<rect x="3" y="4" width="18" height="5" rx="1"/><path d="M5 9v10a2 2 0 0 0 2 2h10a2 2 0 0 0 2-2V9M10 13h4"/>',
          apk:'<rect x="6" y="2" width="12" height="20" rx="2"/><path d="M11 18h2"/>',
          other:'<path d="M14 3H6a2 2 0 0 0-2 2v14a2 2 0 0 0 2 2h12a2 2 0 0 0 2-2V9z"/><path d="M14 3v6h6"/>',
          more:'<circle cx="12" cy="5" r="1"/><circle cx="12" cy="12" r="1"/><circle cx="12" cy="19" r="1"/>',
          grid:'<rect x="3" y="3" width="7" height="7"/><rect x="14" y="3" width="7" height="7"/><rect x="3" y="14" width="7" height="7"/><rect x="14" y="14" width="7" height="7"/>',
          list:'<path d="M8 6h13M8 12h13M8 18h13M3 6h.01M3 12h.01M3 18h.01"/>',
          sortasc:'<path d="M7 4v16M3 16l4 4 4-4"/><path d="M14 6h3M14 12h5M14 18h7"/>',
          sortdesc:'<path d="M7 4v16M3 16l4 4 4-4"/><path d="M14 6h7M14 12h5M14 18h3"/>',
          dl:'<path d="M12 3v12M7 10l5 5 5-5M5 21h14"/>',
          open:'<path d="M15 3h6v6M10 14 21 3M18 13v6a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2V8a2 2 0 0 1 2-2h6"/>',
          copy:'<rect x="9" y="9" width="13" height="13" rx="2"/><path d="M5 15H4a2 2 0 0 1-2-2V4a2 2 0 0 1 2-2h9a2 2 0 0 1 2 2v1"/>',
          back:'<path d="M15 18l-6-6 6-6"/>'
        };
        function svg(n){ return '<svg class="i" viewBox="0 0 24 24">'+(IC[n]||IC.other)+'</svg>'; }
        function folderOf(c){ return (c==='IMAGE'||c==='VIDEO'||c==='AUDIO'||c==='DOCUMENT') ? c : 'OTHER'; }
        function catName(k){ for(var i=0;i<CATS.length;i++) if(CATS[i].k===k) return CATS[i].n; return k; }
        function icOf(c){ var m={IMAGE:'image',VIDEO:'video',AUDIO:'audio',DOCUMENT:'document',ARCHIVE:'archive',APK:'apk'}; return m[c]||'other'; }
        function byToken(t){ for(var i=0;i<DATA.length;i++){ if(DATA[i].t===t) return DATA[i]; } return null; }
        function esc(s){ return String(s).replace(/&/g,'&amp;').replace(/</g,'&lt;').replace(/>/g,'&gt;').replace(/"/g,'&quot;'); }
        function store(k,v){ try{ localStorage.setItem(k,v); }catch(e){} }
        function pref(k,d){ try{ var v=localStorage.getItem(k); return v==null?d:v; }catch(e){ return d; } }

        function fmtSize(b){
          var u=['B','KB','MB','GB','TB'], i=0;
          while(b>=1024 && i<4){ b/=1024; i++; }
          return (i ? b.toFixed(b<10?1:0) : b)+' '+u[i];
        }
        function fmtFiles(n){
          if(T.locale==='pl'){
            var m10=n%10, m100=n%100;
            if(n===1) return n+' '+T.fileOne;
            if(m10>=2 && m10<=4 && (m100<12 || m100>14)) return n+' '+T.fileFew;
            return n+' '+T.fileMany;
          }
          return n+' '+(n===1 ? T.fileOne : T.fileMany);
        }
        function fmtDate(ms){
          try{ return new Date(ms).toLocaleString(T.locale,{dateStyle:'short',timeStyle:'short'}); }
          catch(e){ var d=new Date(ms); function p(x){return (x<10?'0':'')+x;}
            return p(d.getDate())+'.'+p(d.getMonth()+1)+'.'+d.getFullYear()+', '+p(d.getHours())+':'+p(d.getMinutes()); }
        }

        var state={ path:'', token:null, q:'', sort:pref('ns.sort','name'), desc:(pref('ns.desc',null)==='1'), view:pref('ns.view','list') };
        if(pref('ns.desc',null)===null) state.desc=(state.sort==='mtime'||state.sort==='size');
        var sel=new Set(), lastKey=null;

        function fileEntry(f){ return {dir:false, t:f.t, name:f.n, cat:icOf(f.c), size:f.s, mtime:f.d}; }
        function baseFiles(){ return state.path ? DATA.filter(function(f){ return folderOf(f.c)===state.path; }) : DATA; }
        function entries(){
          var qq=state.q.trim().toLowerCase();
          if(qq){ return baseFiles().filter(function(f){ return f.n.toLowerCase().indexOf(qq)>=0; }).map(fileEntry); }
          if(!state.path){
            var out=[];
            CATS.forEach(function(c){
              var fs=DATA.filter(function(f){ return folderOf(f.c)===c.k; });
              if(fs.length){ var mx=0; fs.forEach(function(f){ if(f.d>mx) mx=f.d; });
                out.push({dir:true, key:c.k, name:c.n, cat:icOf(c.k), count:fs.length, mtime:mx, size:0}); }
            });
            return out;
          }
          return baseFiles().map(fileEntry);
        }
        function cmpName(a,b){ var x=a.name.toLowerCase(), y=b.name.toLowerCase(); return x<y?-1:(x>y?1:0); }
        function sortEntries(arr){
          var dir=state.desc?-1:1;
          arr.sort(function(a,b){
            if(a.dir!==b.dir) return a.dir?-1:1;
            var r=0;
            if(state.sort==='size') r=(a.size||0)-(b.size||0);
            else if(state.sort==='mtime') r=(a.mtime||0)-(b.mtime||0);
            else if(state.sort==='cat'){ r=String(a.cat).localeCompare(String(b.cat)); }
            if(r===0) r=cmpName(a,b);
            return r*dir;
          });
          return arr;
        }

        function fileIcoInner(e){
          var s=svg(e.cat);
          if(e.cat==='image'||e.cat==='video') s+='<img class="th" loading="lazy" alt="" src="/thumb/'+e.t+'" onerror="this.remove()">';
          return s;
        }
        function rowHtml(e){
          var cls = e.cat;
          var inner = e.dir ? svg(e.cat) : fileIcoInner(e);
          var sizeTxt = e.dir ? fmtFiles(e.count) : fmtSize(e.size);
          var dateTxt = fmtDate(e.mtime);
          var click = e.dir ? ("openCat('"+e.key+"')") : ("open_('"+e.t+"')");
          var menu = e.dir ? ("catMenu('"+e.key+"',this)") : ("fileMenu('"+e.t+"',this)");
          var cb = e.dir ? '<span></span>'
            : '<input type="checkbox" onclick="event.stopPropagation();selToggle(\''+e.t+'\',this)">';
          var tk = e.dir ? '' : (' data-tk="'+e.t+'"');
          return '<div class="row"'+tk+' onclick="'+click+'">'
            + cb
            + '<div class="ico '+cls+'">'+inner+'</div>'
            + '<div class="name"><span class="nm">'+esc(e.name)+'</span><span class="sub m-only">'+sizeTxt+' · '+dateTxt+'</span></div>'
            + '<div class="meta">'+sizeTxt+'</div>'
            + '<div class="meta">'+dateTxt+'</div>'
            + '<button class="more" title="'+esc(T.more)+'" onclick="event.stopPropagation();'+menu+'">'+svg('more')+'</button>'
            + '</div>';
        }
        function cardHtml(e){
          var cls = e.cat;
          var inner = e.dir ? svg(e.cat) : fileIcoInner(e);
          var click = e.dir ? ("openCat('"+e.key+"')") : ("open_('"+e.t+"')");
          var cb = e.dir ? '' : '<input type="checkbox" onclick="event.stopPropagation();selToggle(\''+e.t+'\',this)">';
          var tk = e.dir ? '' : (' data-tk="'+e.t+'"');
          return '<div class="card"'+tk+' title="'+esc(e.name)+'" onclick="'+click+'">'
            + cb
            + '<div class="thumb"><div class="'+cls+'" style="display:grid;place-items:center;width:100%;height:100%;position:relative">'+inner+'</div></div>'
            + '<div class="cap">'+esc(e.name)+'</div></div>';
        }

        var roots=document.getElementById('roots');
        var crumbs=document.getElementById('crumbs');
        var listing=document.getElementById('listing');

        function renderChrome(){
          roots.innerHTML=''; // single root → no chips (matches desktop inside a drive)
          var c='<a onclick="goTop()">'+esc(T.shared)+'</a>';
          if(state.path) c+=' / <a>'+esc(catName(state.path))+'</a>';
          crumbs.innerHTML=c;
          document.getElementById('sortdir').innerHTML=svg(state.desc?'sortdesc':'sortasc');
          document.getElementById('view').innerHTML=svg(state.view==='list'?'grid':'list');
          document.getElementById('sort').value=state.sort;
        }
        function renderList(force){
          var key=state.path+'|'+state.q+'|'+state.sort+'|'+state.desc+'|'+state.view;
          if(!force && key===lastKey) return;
          lastKey=key;
          var items=sortEntries(entries());
          if(!items.length){
            listing.innerHTML='<div class="list"><div class="empty">'+(state.q?esc(T.nothingFound):esc(T.emptyFolder))+'</div></div>';
            return;
          }
          listing.innerHTML = (state.view==='grid')
            ? ('<div class="grid">'+items.map(cardHtml).join('')+'</div>')
            : ('<div class="list">'+items.map(rowHtml).join('')+'</div>');
          applySel();
        }
        function applySel(){
          document.querySelectorAll('#listing [data-tk]').forEach(function(node){
            var on=sel.has(node.getAttribute('data-tk'));
            node.classList.toggle('sel', on);
            var cb=node.querySelector('input[type=checkbox]'); if(cb) cb.checked=on;
          });
        }

        function viewerHtml(it){
          var stage, kind=docKind(it), cls='stage';
          if(it.c==='IMAGE') stage='<img src="/stream/'+it.t+'" alt="">';
          else if(it.c==='VIDEO') stage='<video controls autoplay playsinline src="/stream/'+it.t+'"></video>';
          else if(it.c==='AUDIO') stage='<audio controls autoplay src="/stream/'+it.t+'"></audio>';
          else if(kind){ cls='stage doc'; stage='<div class="doc-msg"><div class="spinner"></div><div>'+esc(T.loadingPreview)+'</div></div>'; }
          else stage=docMsg(LEGACY_OFFICE.indexOf(extOfName(it.n))>=0 ? T.legacyOffice : T.noPreview);
          return '<div class="viewer" id="viewer"><div class="vbar">'
            +'<button class="btn" onclick="history.back()">'+svg('back')+' '+esc(T.back)+'</button>'
            +'<div class="t">'+esc(it.n)+'</div>'
            +'<div class="vact"><a class="btn" href="/stream/'+it.t+'?dl=1" download="'+esc(it.n)+'">'+svg('dl')+' '+esc(T.download)+'</a></div>'
            +'</div><div class="'+cls+'" id="stage">'+stage+'</div></div>';
        }
        function renderViewer(){
          var v=document.getElementById('viewer'); if(v) v.remove();
          if(state.token){
            var it=byToken(state.token);
            if(it){
              document.body.insertAdjacentHTML('beforeend', viewerHtml(it));
              var kind=docKind(it);
              if(kind && it.c!=='IMAGE' && it.c!=='VIDEO' && it.c!=='AUDIO') loadDoc(it, kind);
            }
          }
        }

        /* ---- document previews: PDF, Office (server-side HTML), text / Markdown / CSV / RTF ---- */
        var OFFICE_EXT=['docx','xlsx','pptx','odt','ods','odp'];
        var LEGACY_OFFICE=['doc','xls','ppt'];
        var TEXT_EXT=['txt','text','md','markdown','log','csv','tsv','json','xml','yaml','yml','ini','conf','cfg',
          'toml','properties','sh','bash','py','js','mjs','ts','css','htm','html','c','h','cpp','hpp','cc','cs',
          'java','kt','kts','gradle','rs','go','rb','php','sql','srt','vtt','nfo','bat','ps1','lua','swift','dart'];
        var TEXT_MAX=6*1024*1024;
        function extOfName(n){ var i=n.lastIndexOf('.'); return i<0 ? '' : n.slice(i+1).toLowerCase(); }
        function docKind(it){
          var e=extOfName(it.n);
          if(e==='pdf') return 'pdf';
          if(OFFICE_EXT.indexOf(e)>=0) return 'office';
          if(e==='rtf') return 'rtf';
          if(TEXT_EXT.indexOf(e)>=0) return 'text';
          return null;
        }
        function docMsg(html){ return '<div class="doc-msg">'+svg('document')+'<div>'+html+'</div></div>'; }
        function stageFor(it){
          var st=document.getElementById('stage');
          return (st && state.token===it.t) ? st : null; // viewer closed or another file opened
        }
        function docFail(it, msg){
          var st=stageFor(it); if(!st) return;
          st.innerHTML=docMsg(esc(msg||T.previewFailed)
            +'<br><br><a class="btn primary" href="/stream/'+it.t+'?dl=1">'+esc(T.downloadFile)+'</a>');
        }
        function loadDoc(it, kind){
          if(kind==='pdf') return loadPdf(it);
          if(kind==='office'){
            fetch('/doc/'+it.t, {cache:'no-store'}).then(function(r){
              return r.text().then(function(t){ if(!r.ok) throw new Error(t || (T.errorPrefix+' '+r.status)); return t; });
            }).then(function(html){
              var st=stageFor(it); if(!st) return;
              var f=document.createElement('iframe');
              f.className='docframe'; f.setAttribute('sandbox',''); f.title=it.n; f.srcdoc=html;
              st.innerHTML=''; st.appendChild(f);
            }).catch(function(e){ docFail(it, e.message); });
            return;
          }
          if(it.s>TEXT_MAX){ docFail(it, T.fileTooLarge); return; }
          fetch('/stream/'+it.t, {cache:'no-store'}).then(function(r){
            if(!r.ok) throw new Error(T.errorPrefix+' '+r.status); return r.text();
          }).then(function(text){
            var st=stageFor(it); if(!st) return;
            var e=extOfName(it.n), inner;
            if(kind==='rtf') inner='<pre class="doc-text">'+esc(rtfToText(text))+'</pre>';
            else if(e==='md'||e==='markdown') inner='<div class="doc-md">'+mdToHtml(text)+'</div>';
            else if(e==='csv'||e==='tsv') inner=csvToTable(text, e==='tsv' ? '\t' : null);
            else inner='<pre class="doc-text">'+esc(text)+'</pre>';
            st.innerHTML='<div class="doc-scroll">'+inner+'</div>';
          }).catch(function(e){ docFail(it, e.message); });
        }

        /* PDF: the browser's own viewer where there is one (desktop), otherwise pages
           rendered on the phone (Android PdfRenderer) and loaded lazily as images. */
        function loadPdf(it){
          if(navigator.pdfViewerEnabled){
            var st=stageFor(it); if(!st) return;
            st.innerHTML='<iframe class="docframe" title="'+esc(it.n)+'" src="/stream/'+it.t+'"></iframe>';
            return;
          }
          fetch('/pdf/'+it.t+'/info', {cache:'no-store'}).then(function(r){
            return r.json().then(function(d){ if(!r.ok || !d.pages) throw new Error(d.error || T.pdfFailed); return d; });
          }).then(function(d){
            var st=stageFor(it); if(!st) return;
            var w=Math.min(st.clientWidth||800, 1000) * (window.devicePixelRatio||1);
            w=Math.max(480, Math.min(1600, Math.round(w)));
            var h='<div class="doc-scroll"><div class="pdfpages">';
            for(var i=0;i<d.pages;i++){
              var sz=d.sizes[i]||d.sizes[0]||[595,842];
              h+='<img loading="lazy" alt="'+esc(T.pageWord)+' '+(i+1)+'" style="aspect-ratio:'+sz[0]+' / '+sz[1]+'" src="/pdf/'+it.t+'/'+i+'?w='+w+'">'
                +'<div class="pn">'+(i+1)+' / '+d.pages+'</div>';
            }
            st.innerHTML=h+'</div></div>';
          }).catch(function(e){ docFail(it, e.message); });
        }

        function mdInline(t){
          var s=esc(t);
          s=s.replace(/`([^`]+)`/g, function(m,a){ return '<code>'+a+'</code>'; });
          s=s.replace(/\*\*([^*]+)\*\*/g, function(m,a){ return '<strong>'+a+'</strong>'; });
          s=s.replace(/(^|[^*])\*([^*]+)\*/g, function(m,a,b){ return a+'<em>'+b+'</em>'; });
          // links: http(s) only; quotes are already escaped so they cannot leave href
          s=s.replace(/\[([^\]]+)\]\((https?:\/\/(?:[^)\s<>&]|&amp;)+)\)/g, function(m,a,b){
            return '<a href="'+b+'" target="_blank" rel="noopener noreferrer">'+a+'</a>'; });
          return s;
        }
        function mdToHtml(src){
          var lines=src.split(/\r?\n/), out=[], list=false, code=null;
          function closeList(){ if(list){ out.push('</ul>'); list=false; } }
          for(var i=0;i<lines.length;i++){
            var ln=lines[i], tr=ln.trim();
            if(tr.indexOf('```')===0){
              if(code){ out.push('<pre class="code">'+esc(code.join('\n'))+'</pre>'); code=null; }
              else { closeList(); code=[]; }
              continue;
            }
            if(code){ code.push(ln); continue; }
            var h=ln.match(/^(#{1,6})\s+(.*)/);
            if(h){ closeList(); var l=Math.min(h[1].length+1,6); out.push('<h'+l+'>'+mdInline(h[2])+'</h'+l+'>'); continue; }
            var li=ln.match(/^\s*(?:[-*+]|\d+[.)])\s+(.*)/);
            if(li){ if(!list){ out.push('<ul>'); list=true; } out.push('<li>'+mdInline(li[1])+'</li>'); continue; }
            closeList();
            if(tr==='---'||tr==='***'||tr==='___'){ out.push('<hr>'); continue; }
            var q=ln.match(/^>\s?(.*)/);
            if(q){ out.push('<blockquote>'+mdInline(q[1])+'</blockquote>'); continue; }
            if(tr!=='') out.push('<p>'+mdInline(ln)+'</p>');
          }
          if(code) out.push('<pre class="code">'+esc(code.join('\n'))+'</pre>');
          closeList();
          return out.join('\n');
        }
        function parseCsv(text, sep){
          if(!sep){ // guess: Polish Excel exports use ';'
            var first=text.split('\n')[0]||'';
            sep=(first.split(';').length>first.split(',').length) ? ';' : ',';
          }
          var rows=[], row=[], field='', q=false;
          for(var i=0;i<text.length;i++){
            var c=text.charAt(i);
            if(q){
              if(c==='"'){ if(text.charAt(i+1)==='"'){ field+='"'; i++; } else q=false; }
              else field+=c;
            } else if(c==='"') q=true;
            else if(c===sep){ row.push(field); field=''; }
            else if(c==='\n'){ row.push(field); rows.push(row); row=[]; field=''; }
            else if(c!=='\r') field+=c;
          }
          if(field || row.length){ row.push(field); rows.push(row); }
          return rows.filter(function(r){ return r.length>1 || (r[0]||'').trim()!==''; });
        }
        function csvToTable(text, sep){
          var rows=parseCsv(text, sep).slice(0, 3000);
          if(!rows.length) return '<pre class="doc-text">'+esc(text)+'</pre>';
          var h='<table class="doc-table"><tr>'+rows[0].map(function(c){ return '<th>'+esc(c)+'</th>'; }).join('')+'</tr>';
          for(var i=1;i<rows.length;i++) h+='<tr>'+rows[i].map(function(c){ return '<td>'+esc(c)+'</td>'; }).join('')+'</tr>';
          return h+'</table>';
        }
        /* RTF → plain text: drops control words and hidden groups (fonts, colours,
           pictures…), decodes \'xx in the document's code page and \uN characters. */
        function rtfToText(s){
          var out=[], stack=[], skip=false, i=0, n=s.length, cp='windows-1252', dec=null;
          function byteChar(v){
            try{ if(!dec) dec=new TextDecoder(cp); return dec.decode(new Uint8Array([v])); }
            catch(e){ return String.fromCharCode(v); }
          }
          var HIDDEN=['fonttbl','colortbl','stylesheet','info','pict','header','footer','headerl','headerr','footerl',
            'footerr','listtable','listoverridetable','rsidtbl','generator','themedata','colorschememapping',
            'latentstyles','datastore','xmlnstbl','object','fldinst','mmathPr','pgdsctbl'];
          while(i<n){
            var c=s.charAt(i);
            if(c==='{'){ stack.push(skip); i++; continue; }
            if(c==='}'){ skip=stack.length ? stack.pop() : false; i++; continue; }
            if(c==='\\'){
              var nx=s.charAt(i+1);
              if(nx==='\\'||nx==='{'||nx==='}'){ if(!skip) out.push(nx); i+=2; continue; }
              if(nx==='*'){ skip=true; i+=2; continue; }
              if(nx==="'"){ var v=parseInt(s.substr(i+2,2),16); if(!skip && !isNaN(v)) out.push(byteChar(v)); i+=4; continue; }
              if(nx==='~'){ if(!skip) out.push(' '); i+=2; continue; }
              var m=/^\\([a-zA-Z]+)(-?\d+)? ?/.exec(s.substr(i,48));
              if(m){
                var w=m[1]; i+=m[0].length;
                if(w==='ansicpg' && m[2]){ cp='windows-'+m[2]; dec=null; }
                else if(w==='par'||w==='line'||w==='row'||w==='sect'||w==='page'){ if(!skip) out.push('\n'); }
                else if(w==='tab'||w==='cell'){ if(!skip) out.push('\t'); }
                else if(w==='u' && m[2]){
                  var u=parseInt(m[2],10); if(u<0) u+=65536;
                  if(!skip) out.push(String.fromCharCode(u));
                  if(s.charAt(i)==='?') i++;
                  else if(s.charAt(i)==='\\' && s.charAt(i+1)==="'") i+=4;
                }
                else if(HIDDEN.indexOf(w)>=0) skip=true;
                continue;
              }
              i+=2; continue;
            }
            if(c==='\r'||c==='\n'){ i++; continue; }
            if(!skip) out.push(c);
            i++;
          }
          return out.join('').replace(/\n{3,}/g,'\n\n').trim();
        }
        function render(){ renderChrome(); renderList(false); renderViewer(); }

        function go(path, token, push){
          state.path=path; state.token=token;
          if(push) history.pushState({path:path,token:token},'');
          render();
        }
        function goTop(){ state.q=''; document.getElementById('q').value=''; sel.clear(); updateSel(); go('', null, true); }
        function openCat(k){ state.q=''; document.getElementById('q').value=''; sel.clear(); updateSel(); go(k, null, true); }
        function open_(t){ go(state.path, t, true); }
        function dl(t){ var a=document.createElement('a'); a.href='/stream/'+t+'?dl=1'; a.download=''; document.body.appendChild(a); a.click(); a.remove(); }

        window.addEventListener('popstate', function(e){
          var s=e.state||{path:'',token:null};
          state.path=s.path||''; state.token=s.token||null; render();
        });

        /* selection */
        function selToggle(t, cb){
          if(sel.has(t)) sel.delete(t); else sel.add(t);
          var node=cb.closest('[data-tk]'); if(node) node.classList.toggle('sel', sel.has(t));
          updateSel();
        }
        function updateSel(){
          var n=sel.size;
          document.getElementById('selbar').classList.toggle('hidden', n===0);
          document.getElementById('selcount').textContent=T.selectedPrefix+n;
        }
        function selDownload(){
          var arr=Array.from(sel), i=0;
          (function next(){ if(i>=arr.length) return; dl(arr[i]); i++; setTimeout(next, 500); })();
        }
        function selClear(){ sel.clear(); applySel(); updateSel(); }

        /* context menu */
        function closeMenus(){ document.querySelectorAll('.menu,.menu-backdrop').forEach(function(x){ x.remove(); });
          document.removeEventListener('mousedown', outside); }
        function outside(ev){ var m=document.querySelector('.menu'); if(m && !m.contains(ev.target)) closeMenus(); }
        function openMenu(itemsArr, anchor){
          closeMenus();
          var m=document.createElement('div'); m.className='menu';
          itemsArr.forEach(function(it){
            var b=document.createElement('button'); b.className=it[3]||'';
            b.innerHTML=svg(it[0])+'<span>'+it[1]+'</span>';
            b.onclick=function(){ closeMenus(); it[2](); };
            m.appendChild(b);
          });
          var mobile = window.matchMedia('(max-width:640px)').matches;
          if(mobile){
            m.classList.add('sheet');
            var bd=document.createElement('div'); bd.className='menu-backdrop'; bd.onclick=closeMenus;
            document.body.appendChild(bd); document.body.appendChild(m);
          } else {
            document.body.appendChild(m);
            var r=m.getBoundingClientRect(), a=anchor.getBoundingClientRect();
            var x=a.right-r.width, y=a.bottom+6;
            m.style.left=Math.max(8, Math.min(x, innerWidth-r.width-8))+'px';
            m.style.top=Math.max(8, Math.min(y, innerHeight-r.height-8))+'px';
            setTimeout(function(){ document.addEventListener('mousedown', outside); }, 0);
          }
        }
        function fileMenu(t, anchor){
          openMenu([
            ['open', T.open, function(){ open_(t); }],
            ['dl', T.download, function(){ dl(t); }],
            ['copy', T.copyLink, function(){ copyLink(t); }]
          ], anchor);
        }
        function catMenu(k, anchor){ openMenu([['open', T.openFolder, function(){ openCat(k); }]], anchor); }
        function copyLink(t){
          var url=location.origin+'/stream/'+t;
          if(navigator.clipboard){ navigator.clipboard.writeText(url).then(function(){ toast(T.linkCopied); }, function(){ toast(url); }); }
          else { toast(url); }
        }
        function toast(msg){ var t=document.createElement('div'); t.className='toast'; t.textContent=msg;
          document.body.appendChild(t); setTimeout(function(){ t.remove(); }, 2600); }

        /* block detection */
        function revoked(){
          if(window._revoked) return; window._revoked=true;
          document.body.innerHTML='<div class="center"><div class="panel login" style="max-width:380px">'
            +'<h1 style="font-size:28px;letter-spacing:.06em;margin:0 0 8px">'+esc(T.accessDeniedTitle)+'</h1>'
            +'<div class="muted">'+esc(T.accessRevoked)+'</div></div></div>';
        }
        function heartbeat(){
          fetch('/await', {cache:'no-store'}).then(function(r){ return r.json(); }).then(function(d){
            if(d.status==='blocked' || d.status==='denied'){ revoked(); return; }
            if(d.status==='none'){ location.href='/login'; return; }
            setTimeout(heartbeat, 4000);
          }).catch(function(){ setTimeout(heartbeat, 6000); });
        }

        /* wiring */
        document.getElementById('q').addEventListener('input', function(e){ state.q=e.target.value; sel.clear(); updateSel(); renderList(true); });
        document.getElementById('sort').addEventListener('change', function(e){
          state.sort=e.target.value; state.desc=(state.sort==='mtime'||state.sort==='size');
          store('ns.sort',state.sort); store('ns.desc',state.desc?'1':'0'); renderChrome(); renderList(true);
        });
        document.getElementById('sortdir').addEventListener('click', function(){ state.desc=!state.desc; store('ns.desc',state.desc?'1':'0'); renderChrome(); renderList(true); });
        document.getElementById('view').addEventListener('click', function(){ state.view=(state.view==='list'?'grid':'list'); store('ns.view',state.view); renderChrome(); renderList(true); });
        document.getElementById('seldl').addEventListener('click', selDownload);
        document.getElementById('selclear').addEventListener('click', selClear);

        history.replaceState({path:'',token:null},'');
        render();
        setTimeout(heartbeat, 4000);
    """.trimIndent()

    /**
     * "Wyślij pliki": shown only while the owner accepts files (polls /upload/info).
     * Files go one by one as raw XHR bodies (POST /upload?name=…) with a progress bar;
     * blocked types and over-limit files are flagged before sending. No '$'.
     */
    private val UPLOAD_JS = """
        var UP={info:null, queue:[], busy:false};
        function upEl(id){ return document.getElementById(id); }
        function upFetchInfo(cb){
          fetch('/upload/info',{cache:'no-store'}).then(function(r){ return r.json(); }).then(function(d){
            UP.info=d; upEl('upbtn').classList.toggle('hidden', !d.enabled);
            if(!d.enabled && !UP.busy) upEl('upwrap').classList.add('hidden');
            upEl('upinfo').textContent=upInfoText();
            if(cb) cb(d);
          }).catch(function(){});
        }
        function upInfoText(){
          var d=UP.info; if(!d) return '';
          if(!d.enabled) return T.upDisabled;
          if(d.limit<0) return T.upUnlimited;
          return T.upLimitPrefix+d.limitLabel+T.upRemaining+fmtSize(d.remaining);
        }
        function upOpen(){ upEl('upwrap').classList.remove('hidden'); upFetchInfo(); }
        function upClose(){ upEl('upwrap').classList.add('hidden'); }
        function upExt(n){
          while(n.length && (n.charAt(n.length-1)==='.' || n.charAt(n.length-1)===' ')) n=n.slice(0,-1);
          var i=n.lastIndexOf('.'); return i<0 ? '' : n.slice(i+1).toLowerCase();
        }
        function upSet(it, cls, txt, pct){
          var st=it.row.querySelector('.st'); st.className='st '+(cls||''); st.textContent=txt;
          var pr=it.row.querySelector('.prog');
          if(pct!=null) pr.firstChild.style.width=pct+'%';
          pr.style.display=(cls==='ok'||cls==='bad') ? 'none' : '';
        }
        function upAdd(files){
          var list=upEl('uplist'), d=UP.info;
          for(var i=0;i<files.length;i++){
            var f=files[i];
            var row=document.createElement('div'); row.className='upitem';
            row.innerHTML='<span class="nm"></span><span class="st"></span><div class="prog"><i></i></div>';
            row.querySelector('.nm').textContent=f.name+' ('+fmtSize(f.size)+')';
            list.insertBefore(row, list.firstChild);
            var it={f:f, row:row};
            if(d && d.blocked && d.blocked.indexOf(upExt(f.name))>=0){ upSet(it,'bad', T.upRejectedExec); continue; }
            upSet(it,'', T.upQueued, 0);
            UP.queue.push(it);
          }
          upNext();
        }
        function upNext(){
          if(UP.busy) return;
          var it=UP.queue.shift(); if(!it) return;
          var d=UP.info;
          if(d && d.limit>=0 && it.f.size>d.remaining){
            upSet(it,'bad', T.upOverLimit+fmtSize(d.remaining)+')'); upNext(); return;
          }
          UP.busy=true;
          var x=new XMLHttpRequest();
          x.open('POST','/upload?name='+encodeURIComponent(it.f.name));
          x.setRequestHeader('X-NearServer','1');
          x.upload.onprogress=function(e){ if(e.lengthComputable){ var p=Math.floor(e.loaded*100/e.total); upSet(it,'',p+'%',p); } };
          x.onload=function(){
            if(x.responseURL && x.responseURL.indexOf('/login')>=0){ location.href='/login'; return; }
            var r=null; try{ r=JSON.parse(x.responseText); }catch(e){}
            if(x.status===201 && r && r.ok){
              upSet(it,'ok', r.name===it.f.name ? T.upSent : (T.upSentAs+r.name), 100);
              if(UP.info && r.remaining>=0) UP.info.remaining=r.remaining;
              upEl('upinfo').textContent=upInfoText();
            } else {
              upSet(it,'bad', (r && r.error) ? r.error : (T.errorPrefix+' '+x.status));
              upFetchInfo();
            }
            UP.busy=false; upNext();
          };
          x.onerror=function(){
            upSet(it,'bad', T.upConnBroken);
            UP.busy=false; upFetchInfo(); upNext();
          };
          upSet(it,'','0%',0);
          x.send(it.f);
        }
        upEl('upbtn').addEventListener('click', upOpen);
        upEl('upclose').addEventListener('click', upClose);
        upEl('upwrap').addEventListener('click', function(e){ if(e.target===upEl('upwrap')) upClose(); });
        upEl('upfile').addEventListener('change', function(){ upAdd(this.files); this.value=''; });
        var drop=upEl('drop');
        drop.addEventListener('dragover', function(e){ e.preventDefault(); drop.classList.add('over'); });
        drop.addEventListener('dragleave', function(){ drop.classList.remove('over'); });
        drop.addEventListener('drop', function(e){ e.preventDefault(); drop.classList.remove('over'); if(e.dataTransfer && e.dataTransfer.files) upAdd(e.dataTransfer.files); });
        upFetchInfo();
        setInterval(upFetchInfo, 10000);
    """.trimIndent()

    private fun jsonEscape(s: String): String {
        val sb = StringBuilder()
        for (ch in s) {
            when (ch) {
                '\\' -> sb.append("\\\\")
                '"' -> sb.append("\\\"")
                '\n' -> sb.append("\\n")
                '\r' -> sb.append("\\r")
                '\t' -> sb.append("\\t")
                '<' -> sb.append("\\u003c")
                else -> if (ch < ' ') sb.append("\\u%04x".format(ch.code)) else sb.append(ch)
            }
        }
        return sb.toString()
    }

    private fun page(title: String, body: String): String = """
        <!doctype html>
        <html lang="${Lang.code}">
        <head>
            <meta charset="utf-8"/>
            <meta name="viewport" content="width=device-width, initial-scale=1"/>
            <link rel="icon" type="image/svg+xml" href="/favicon.svg"/>
            <title>${escape(title)}</title>
            <style>$STYLE</style>
        </head>
        <body>$body</body>
        </html>
    """.trimIndent()

    private fun escape(s: String): String = s
        .replace("&", "&amp;")
        .replace("<", "&lt;")
        .replace(">", "&gt;")
        .replace("\"", "&quot;")
}
