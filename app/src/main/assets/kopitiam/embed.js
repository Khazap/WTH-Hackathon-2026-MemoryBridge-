// MemoryKaki embedding layer for the Kopitiam V7 page.
//
// Loaded after the game script. Only active with ?embedded=1 (the Android app). It does NOT
// change game mechanics: the board, hand tracking, gestures and scoring are V7's own code.
// It only (1) hides the standalone page chrome, (2) reports game state to the app, and
// (3) exposes a small command API, so the app's native screens own the whole experience.
//
// Contract (mirrored in KopitiamContract.kt). Swapping this WebView board for a native one
// (option B) means implementing the same commands and events in Kotlin.
//   events  -> MemoryKakiAndroid.onGuide(json)   {type:'guide', stage, title, text, actions[], camera{...}, order{...}}
//              MemoryKakiAndroid.onResult(json)  {type:'result', score, good, checks[{name,ok}], order{...}}
//   commands <- MemoryKakiPage.newOrder() / begin() / next() / reset() / action(i) / cameraOn() / cameraOff() / hush() / stop()
(function () {
  if (new URLSearchParams(location.search).get('embedded') !== '1') return;
  document.documentElement.classList.add('mk-embedded');

  var css = document.createElement('style');
  css.textContent = [
    // Everything except the play board is now drawn by the app.
    '.mk-embedded header,.mk-embedded .hero,.mk-embedded .customer,.mk-embedded .footerbar,',
    '.mk-embedded .handstatus,.mk-embedded .statusbar,.mk-embedded #voiceStatus,',
    '.mk-embedded #intro,.mk-embedded #result,.mk-embedded #helpModal,.mk-embedded #voiceModal{display:none!important}',
    '.mk-embedded body{background:#f7f0df}',
    '.mk-embedded main{max-width:none;padding:0;margin:0}',
    '.mk-embedded .board{border-radius:0;border:0}'
  ].join('');
  document.head.appendChild(css);

  function bridge() { return window.MemoryKakiAndroid; }
  function text(id) { var el = document.getElementById(id); return el ? el.textContent.trim() : ''; }

  var lastGuide = '';
  function emitGuide() {
    try {
      var acts = Array.prototype.map.call(document.getElementById('actions').children, function (b) {
        return { label: b.textContent.trim(), enabled: !b.disabled };
      });
      var payload = JSON.stringify({
        type: 'guide',
        stage: stage,
        title: text('guideTitle'),
        text: text('guideText'),
        note: text('worknote'),
        actions: acts,
        camera: {
          status: text('camStatus'),
          hint: text('camHint'),
          live: document.getElementById('dot').classList.contains('live')
        },
        order: { drink: order.drink, spread: order.spread, text: orderText() }
      });
      if (payload !== lastGuide) {
        lastGuide = payload;
        if (bridge() && bridge().onGuide) bridge().onGuide(payload);
      }
    } catch (e) { console.warn('MemoryKaki guide failed: ' + e); }
  }

  function emitResult() {
    try {
      var checks = Array.prototype.map.call(document.querySelectorAll('#checks .checkrow'), function (row) {
        var span = row.querySelector('span');
        return { name: span ? span.textContent.trim() : row.textContent.trim(), ok: row.classList.contains('yes') };
      });
      var score = checks.filter(function (c) { return c.ok; }).length;
      var payload = JSON.stringify({
        type: 'result', score: score, good: score === checks.length, checks: checks,
        order: { drink: order.drink, spread: order.spread, text: orderText() }
      });
      if (bridge() && bridge().onResult) bridge().onResult(payload);
    } catch (e) { console.warn('MemoryKaki result failed: ' + e); }
  }

  // Wrap (not replace) V7 functions so its own behaviour runs first.
  var baseRenderGuide = renderGuide;
  renderGuide = function () { var r = baseRenderGuide.apply(this, arguments); emitGuide(); return r; };
  var baseCameraStatus = cameraStatus;
  cameraStatus = function () { var r = baseCameraStatus.apply(this, arguments); emitGuide(); return r; };
  var baseServe = serve;
  serve = function () {
    stopAudio();
    var r = baseServe.apply(this, arguments);
    stopAudio(); // the app speaks the feedback itself
    emitResult();
    return r;
  };
  // Gesture-driven changes (grab, pour, stir...) do not always re-render the guide; poll cheaply.
  setInterval(emitGuide, 400);

  var page = window.MemoryKakiPage || {};
  page.newOrder = function () { stopAudio(); startRound(true); emitGuide(); };
  page.sameOrder = function () { stopAudio(); startRound(false); emitGuide(); };
  page.begin = function () { stopAudio(); if (stage === 'listen') enterCoffee(); emitGuide(); };
  page.next = function () { advance(); emitGuide(); };
  page.reset = function () { if (active()) resetCounter(stage); emitGuide(); };
  page.action = function (i) {
    var b = document.getElementById('actions').children[i];
    if (b && !b.disabled) b.click();
    emitGuide();
  };
  page.cameraOn = function () { if (!stream && !document.getElementById('cameraStart').disabled) document.getElementById('cameraStart').click(); };
  page.cameraOff = function () { stopCamera(); emitGuide(); };
  page.hush = function () { stopAudio(); };
  page.stop = function () { stopCamera(); stopAudio(); };
  page.state = function () { emitGuide(); return lastGuide; };
  window.MemoryKakiPage = page;
  console.log('MemoryKaki embed ready, bridge=' + !!bridge());
  // Android WebView resolves vh against the size at page load (0 while hidden under the start
  // screen), so size the board from the live window height instead.
  function fitBoard() {
    var h = Math.max(window.innerHeight, 260);
    var board = document.getElementById('board');
    if (board && board.style.height !== h + 'px') board.style.setProperty('height', h + 'px', 'important');
  }
  window.addEventListener('resize', fitBoard);
  setInterval(fitBoard, 1000);
  fitBoard();
  emitGuide();
})();
