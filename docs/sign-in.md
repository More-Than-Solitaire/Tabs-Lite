---
title: Sign in to Tabs Lite
permalink: /sign-in/
sitemap: false
---

<div id="sign-in-link" hidden>
  <h1>Finish signing in to Tabs Lite</h1>

  <div id="sign-in-android" hidden>
    <p>Tap the button to finish signing in in the Tabs Lite app.</p>
    <p>
      <a id="open-in-app" class="open-in-app" href="https://play.google.com/store/apps/details?id=com.gbros.tabslite"><strong>Open in Tabs Lite</strong></a>
    </p>
    <p>If you asked for the link on a different device, the app will ask for your email address to finish signing in here.</p>
  </div>

  <div id="sign-in-other" hidden>
    <p>Tabs Lite is an Android app, so the sign-in link has to be opened on your Android phone or tablet. Scan this code with it to finish signing in:</p>
    <div id="qr-code" style="max-width: 320px; margin: 1.5em 0;"></div>
    <p>If you asked for the link on a different device, the app will ask for your email address to finish signing in.</p>
  </div>

  <p>This link works once and expires after a few hours. If it doesn't work, ask for a new one from the Tabs Lite app.</p>
</div>

<div id="sign-in-generic">
  <h1>Sign in to Tabs Lite</h1>
  <p>To sign in, open Tabs Lite on your Android device and go to Account, then ask for a sign-in link. Open the emailed link on that device, or open it here to get a code to scan.</p>
  <p><a href="https://play.google.com/store/apps/details?id=com.gbros.tabslite">Get Tabs Lite on Google Play</a></p>
</div>

<script src="{{ '/assets/js/qrcode.js' | relative_url }}"></script>
<script>
  // Emailed sign-in links open this page when the Tabs Lite app doesn't handle them, for
  // example when the email is read on a computer. The link's query string (mode, oobCode,
  // apiKey) is what the app needs, so hand the whole URL over by QR code or app intent.
  // The QR code is generated in the browser: the link is never sent anywhere.
  (function () {
    var params = new URLSearchParams(window.location.search);
    if (params.get("mode") !== "signIn" || !params.get("oobCode")) {
      return;
    }
    document.getElementById("sign-in-generic").hidden = true;
    document.getElementById("sign-in-link").hidden = false;

    if (/Android/i.test(navigator.userAgent)) {
      // launches the app if it is installed, and falls back to the Play Store listing if not
      var playUrl = "https://play.google.com/store/apps/details?id=com.gbros.tabslite";
      document.getElementById("open-in-app").href =
        "intent://tabslite.com/sign-in/" + window.location.search +
        "#Intent;scheme=https;package=com.gbros.tabslite;" +
        "S.browser_fallback_url=" + encodeURIComponent(playUrl) + ";end";
      document.getElementById("sign-in-android").hidden = false;
      return;
    }

    var qr = qrcode(0, "M");
    qr.addData(window.location.href);
    qr.make();
    var container = document.getElementById("qr-code");
    container.innerHTML = qr.createSvgTag({ cellSize: 6, margin: 4, scalable: true, title: "QR code of this sign-in link" });
    document.getElementById("sign-in-other").hidden = false;
  })();
</script>
