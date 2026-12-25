(function () {
  try {
    var docs = [];
    function collect(win, depth) {
      if (depth > 3) return;
      var d = null;
      try { d = win.document; } catch (e) { return; }
      if (!d || docs.indexOf(d) >= 0) return;
      docs.push(d);
      var frames = [];
      try { frames = d.querySelectorAll("iframe,frame"); } catch (e) {}
      for (var i = 0; i < frames.length; i++) {
        try {
          if (frames[i].contentWindow) collect(frames[i].contentWindow, depth + 1);
        } catch (e2) {}
      }
    }
    collect(window, 0);

    function txt(el) {
      var s = "";
      try { s = el.innerText || el.textContent || ""; } catch (e) {}
      return String(s).replace(/\u00a0/g, " ");
    }
    function findSemester() {
      var re = /\b(20\d{2})\s*[-—–~]\s*(20\d{2})\s*[-—–~]\s*([12])\b/;
      for (var i = 0; i < docs.length; i++) {
        var sel = docs[i].querySelector('select[name="xnxq"]');
        if (sel) {
          var v = String(sel.value || "");
          if (!v && sel.options && sel.selectedIndex >= 0) {
            v = String(sel.options[sel.selectedIndex].value || sel.options[sel.selectedIndex].text || "");
          }
          var m0 = v.match(re);
          if (m0) return m0[1] + "-" + m0[2] + "-" + m0[3];
        }
      }
      for (var j = 0; j < docs.length; j++) {
        var body = docs[j].body ? txt(docs[j].body) : "";
        var m = body.match(/(20\d{2})\s*[-—–~]\s*(20\d{2})\s*学年第\s*([12一二])\s*学期/);
        if (m) return m[1] + "-" + m[2] + "-" + (m[3] === "二" ? "2" : (m[3] === "一" ? "1" : m[3]));
      }
      return "";
    }

    for (var di = 0; di < docs.length; di++) {
      var tables = [];
      try { tables = docs[di].querySelectorAll("table"); } catch (e) {}
      for (var ti = 0; ti < tables.length; ti++) {
        var rows = tables[ti].rows || [];
        for (var r = 0; r < rows.length && r < 10; r++) {
          var flat = txt(rows[r]).replace(/\s+/g, " ");
          var days = flat.match(/(?:星期|周)\s*[一二三四五六日天]/g);
          if (days && days.length >= 5) {
            var wk = flat.match(/(\d{1,2})\s*周/);
            if (wk) {
              var w = parseInt(wk[1], 10);
              if (w >= 1 && w <= 30) {
                var dates = [];
                var dmap = {"一": 0, "二": 1, "三": 2, "四": 3, "五": 4, "六": 5, "日": 6, "天": 6};
                var dre = /(?:星期|周)\s*([一二三四五六日天])\s*(\d{1,2})\s*[-/.月]\s*(\d{1,2})/g, dm;
                while ((dm = dre.exec(flat)) !== null) {
                  if (dmap[dm[1]] !== undefined) {
                    dates[dmap[dm[1]]] = ("0" + parseInt(dm[2], 10)).slice(-2) + "-" + ("0" + parseInt(dm[3], 10)).slice(-2);
                  }
                }
                return JSON.stringify({status: "OK", week: w, semester: findSemester(), dates: dates});
              }
            }
          }
        }
      }
    }

    var all = "";
    for (var k = 0; k < docs.length; k++) {
      all += "\n" + (docs[k].body ? txt(docs[k].body) : "");
    }
    var login = /统一身份认证|统一认证|请输入密码|账号登录|用户登录|登录教务|验证码登录/.test(all);
    for (var n = 0; n < docs.length && !login; n++) {
      try { if (docs[n].querySelector('input[type="password"]')) login = true; } catch (e) {}
    }
    return JSON.stringify({status: "WAIT", hint: login ? "LOGIN" : "LOADING"});
  } catch (e) {
    return JSON.stringify({status: "WAIT", hint: "LOADING", error: String(e)});
  }
})()
