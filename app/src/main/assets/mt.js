(function () {
  if (window.__mt) return;
  var CJK = /[\u3040-\u30ff\u3400-\u4dbf\u4e00-\u9fff\uac00-\ud7af\u1100-\u11ff\uff66-\uff9f]/;
  var SKIP = { SCRIPT: 1, STYLE: 1, NOSCRIPT: 1, TEXTAREA: 1 };
  var mt = window.__mt = {
    on: false, seq: 0, nodes: {}, seen: new WeakMap(),
    orig: new Map(), obs: null, timer: null
  };

  function send(batch) {
    try { Android.translate(JSON.stringify(batch)); } catch (e) {}
  }

  function scan() {
    if (!mt.on || !document.body) return;
    var walker = document.createTreeWalker(document.body, NodeFilter.SHOW_TEXT, null);
    var batch = [], n;
    while ((n = walker.nextNode())) {
      var p = n.parentNode;
      if (!p || SKIP[p.nodeName]) continue;
      var v = n.nodeValue;
      if (!v || !CJK.test(v)) continue;
      if (mt.seen.get(n) === v) continue;
      mt.seen.set(n, v);
      var id = ++mt.seq;
      mt.nodes[id] = n;
      batch.push({ i: id, t: v.trim() });
      if (batch.length >= 40) { send(batch); batch = []; }
    }
    if (batch.length) send(batch);
  }

  mt.apply = function (list) {
    if (!mt.on) return;
    for (var k = 0; k < list.length; k++) {
      var it = list[k];
      var n = mt.nodes[it.i];
      delete mt.nodes[it.i];
      if (!n || !n.parentNode) continue;
      var old = n.nodeValue;
      if (!mt.orig.has(n)) mt.orig.set(n, old);
      var m = /^(\s*)[\s\S]*?(\s*)$/.exec(old);
      var nv = m[1] + it.t + m[2];
      mt.seen.set(n, nv);
      n.nodeValue = nv;
    }
  };

  mt.start = function () {
    if (mt.on) { scan(); return; }
    mt.on = true;
    scan();
    mt.obs = new MutationObserver(function () {
      clearTimeout(mt.timer);
      mt.timer = setTimeout(scan, 250);
    });
    if (document.body) {
      mt.obs.observe(document.body, { childList: true, subtree: true, characterData: true });
    }
  };

  mt.stop = function () {
    mt.on = false;
    if (mt.obs) { mt.obs.disconnect(); mt.obs = null; }
    clearTimeout(mt.timer);
    mt.orig.forEach(function (old, n) { if (n.parentNode) n.nodeValue = old; });
    mt.orig.clear();
    mt.seen = new WeakMap();
    mt.nodes = {};
  };
})();
