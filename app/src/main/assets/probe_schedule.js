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
      return String(s).replace(/\u00a0/g, "\n").replace(/\r/g, "\n");
    }
    function norm(raw) {
      return String(raw || "")
        .replace(/\u200b|\ufeff/g, "")
        .replace(/\u3000/g, " ")
        .split(/\r?\n/)
        .map(function (x) { return x.replace(/^[\s\-•]+|[\s]+$/g, ""); })
        .filter(function (x) { return x.length > 0; })
        .join("\n");
    }
    function flat(raw) { return String(raw || "").replace(/\s+/g, " ").trim(); }

    var DAY_MAP = {"一": 0, "二": 1, "三": 2, "四": 3, "五": 4, "六": 5, "日": 6, "天": 6};
    var DEFAULT_TIMES = {
      "1": ["08:45", "09:30"], "2": ["09:35", "10:20"],
      "3": ["10:30", "11:15"], "4": ["11:20", "12:05"],
      "5": ["13:30", "14:15"], "6": ["14:20", "15:05"],
      "7": ["15:15", "16:00"], "8": ["16:05", "16:50"]
    };
    var chosen = null;
    for (var di = 0; di < docs.length && !chosen; di++) {
      var tables = [];
      try { tables = docs[di].querySelectorAll("table"); } catch (e) {}
      for (var ti = 0; ti < tables.length && !chosen; ti++) {
        var rs0 = tables[ti].rows || [];
        if (rs0.length < 3) continue;
        for (var hr = 0; hr < rs0.length && hr < 10; hr++) {
          var m = flat(txt(rs0[hr])).match(/(?:星期|周)\s*[一二三四五六日天]/g);
          if (m && m.length >= 5) { chosen = {doc: docs[di], table: tables[ti], header: hr}; break; }
        }
      }
    }
    if (!chosen) {
      var all = "";
      for (var z = 0; z < docs.length; z++) all += "\n" + (docs[z].body ? txt(docs[z].body) : "");
      var login = /统一身份认证|统一认证|请输入密码|账号登录|用户登录|验证码登录/.test(all);
      return JSON.stringify({status: "WAIT", hint: login ? "LOGIN" : "LOADING"});
    }

    var table = chosen.table, rows = table.rows, header = chosen.header;
    var occ = {}, maxCol = 0;
    for (var r = header; r < rows.length; r++) {
      var tr = rows[r], col = 0, cells = tr.cells || [];
      for (var j = 0; j < cells.length; j++) {
        while (occ[r + "_" + col]) col++;
        var cell = cells[j];
        var rowSpan = Math.max(1, cell.rowSpan || 1), colSpan = Math.max(1, cell.colSpan || 1);
        for (var rr = 0; rr < rowSpan && r + rr < rows.length; rr++) {
          for (var cc = 0; cc < colSpan; cc++) {
            occ[(r + rr) + "_" + (col + cc)] = {cell: cell, baseRow: r, baseCol: col, rows: rowSpan, cols: colSpan};
          }
        }
        col += colSpan;
        if (col > maxCol) maxCol = col;
      }
    }
    var dayCols = {}, hc = occ[header + "_0"] ? 0 : 0;
    for (var c = 0; c < maxCol; c++) {
      var ho = occ[header + "_" + c];
      if (!ho) continue;
      var hraw = txt(ho.cell), wm = /(?:星期|周)\s*([一二三四五六日天])/g, mm;
      while ((mm = wm.exec(hraw)) !== null) {
        if (DAY_MAP[mm[1]] !== undefined) dayCols[DAY_MAP[mm[1]]] = c;
      }
    }
    var usedCols = {};
    for (var dc in dayCols) if (dayCols.hasOwnProperty(dc)) usedCols[dayCols[dc]] = true;
    function periodFromCell(raw) {
      var s = flat(raw);
      var firstTime = /(\d{1,2})\s*[:：]\s*(\d{2})/.exec(s);
      var prefix = firstTime ? s.substring(0, firstTime.index) : s;
      var pm = /(\d{1,2})/.exec(prefix);
      if (!pm) return -1;
      var v = parseInt(pm[1], 10);
      return v >= 1 && v <= 20 ? v : -1;
    }
    var periodCol = -1, bestScore = -1;
    for (var pc = 0; pc < maxCol; pc++) {
      if (usedCols[pc]) continue;
      var score = 0;
      for (var pr0 = header + 1; pr0 < rows.length; pr0++) {
        var po = occ[pr0 + "_" + pc];
        if (!po || po.baseRow !== pr0) continue;
        if (periodFromCell(txt(po.cell)) > 0) score++;
      }
      if (score > bestScore) { bestScore = score; periodCol = pc; }
    }
    if (periodCol < 0 || bestScore < 2) {
      return JSON.stringify({status: "WAIT", hint: "LOADING"});
    }

    var periodRows = {};
    for (var rp = header + 1; rp < rows.length; rp++) {
      var po2 = occ[rp + "_" + periodCol];
      if (!po2 || po2.baseRow !== rp) continue;
      var pt = flat(txt(po2.cell));
      var period = periodFromCell(pt);
      if (period < 1) continue;
      var times = [], tm = /(\d{1,2})\s*[:：]\s*(\d{2})/g, x;
      while ((x = tm.exec(pt)) !== null) {
        times.push(("0" + parseInt(x[1], 10)).slice(-2) + ":" + x[2]);
      }
      var fallback = DEFAULT_TIMES[String(period)] || ["", ""];
      periodRows[rp] = {
        period: period,
        startTime: times[0] || fallback[0],
        endTime: times[1] || fallback[1]
      };
    }

    function isCode(s) { return /^\d{8,14}$/.test(s.replace(/\s+/g, "")); }
    function isExamType(s) { return /^(考试|考查|补考|缓考|重考|重修|正常考试|集中考试|分散考试)$/.test(s); }
    function splitTeacherWeek(s) {
      var m = /^(.*?)[\s]+((?:第\s*)?[0-9０-９]+(?:[-~—–至][0-9０-９]+)?(?:[、,，][0-9０-９]+(?:[-~—–至][0-9０-９]+)?)*\s*周(?:\s*[（(]?\s*[单双]\s*[)）]?)?)$/.exec(s);
      if (m) return {teacher: m[1].replace(/[,，、]+$/g, "").trim(), weeks: m[2].replace(/\s+/g, "")};
      return {teacher: "", weeks: s};
    }
    function parseWeeks(spec) {
      if (!spec) return [];
      var s = String(spec).replace(/[０-９]/g, function (ch) { return String.fromCharCode(ch.charCodeAt(0) - 0xFEE0); });
      var odd = s.indexOf("单") >= 0, even = s.indexOf("双") >= 0;
      s = s.replace(/第|周|[（(][单双][)）]|[（()）\s]/g, "");
      var out = [];
      var parts = s.split(/[,，、;；]+/);
      for (var i = 0; i < parts.length; i++) {
        var part = parts[i];
        if (!part) continue;
        var m = /^(\d{1,2})(?:[-~—–至](\d{1,2}))?/.exec(part);
        if (!m) continue;
        var a = parseInt(m[1], 10), b = m[2] ? parseInt(m[2], 10) : a;
        if (a > b) { var tmp = a; a = b; b = tmp; }
        if (a < 1) a = 1;
        if (b > 30) b = 30;
        for (var w = a; w <= b; w++) {
          if (odd && w % 2 === 0) continue;
          if (even && w % 2 !== 0) continue;
          if (out.indexOf(w) < 0) out.push(w);
        }
      }
      out.sort(function (a, b) { return a - b; });
      return out;
    }
    function parseCell(raw) {
      var lines = norm(raw).split("\n");
      var cleanLines = [];
      for (var i = 0; i < lines.length; i++) cleanLines.push(lines[i].replace(/\s+/g, " ").trim());
      var hasCode = false;
      for (var q = 0; q < cleanLines.length; q++) if (isCode(cleanLines[q])) { hasCode = true; break; }
      if (!hasCode) {
        var stuffed = String(raw || "").replace(/(\d{8,14})/g, "\n$1\n");
        var parts = norm(stuffed).split("\n");
        cleanLines = [];
        for (var q2 = 0; q2 < parts.length; q2++) cleanLines.push(parts[q2].replace(/\s+/g, " ").trim());
      }
      var chunks = [], cur = null;
      for (var k = 0; k < cleanLines.length; k++) {
        var line = cleanLines[k];
        if (!line) continue;
        if (isCode(line)) {
          if (cur) chunks.push(cur);
          cur = {code: line.replace(/\s+/g, ""), fields: []};
        } else if (cur) {
          cur.fields.push(line);
        }
      }
      if (cur) chunks.push(cur);
      var out = [];
      for (var ci = 0; ci < chunks.length; ci++) {
        var fields = chunks[ci].fields;
        if (!fields.length) continue;
        var name = fields.shift().replace(/^[\-:：\s]+|[\s]+$/g, "");
        if (!name) continue;
        var teacher = "", weeks = "", room = "", type = "";
        for (var fi = 0; fi < fields.length; fi++) {
          var f = fields[fi];
          if (!f) continue;
          if (isExamType(f)) { type = f; continue; }
          if (!weeks && f.indexOf("周") >= 0) {
            var tw = splitTeacherWeek(f);
            teacher = tw.teacher; weeks = tw.weeks;
            continue;
          }
          if (!room && !/^(教学班|班级|课程性质|学分|备注|任课教师|上课地点)[:：]?/.test(f)) {
            room = f.replace(/^(教室|地点|上课地点)[:：]?/g, "").trim();
            continue;
          }
        }
        out.push({code: chunks[ci].code, name: name, teacher: teacher, weeks: weeks, room: room, type: type});
      }
      return out;
    }

    var rawLessons = [], seenCells = [], seenLesson = {};
    for (var rb = header + 1; rb < rows.length; rb++) {
      var pr = periodRows[rb];
      if (!pr) continue;
      for (var day = 0; day < 7; day++) {
        if (dayCols[day] === undefined) continue;
        var o = occ[rb + "_" + dayCols[day]];
        if (!o) continue;
        if (seenCells.indexOf(o.cell) >= 0) continue;
        seenCells.push(o.cell);
        var entries = parseCell(txt(o.cell));
        if (!entries.length) continue;
        var endRow = Math.min(rows.length - 1, o.baseRow + o.rows - 1);
        for (var e = 0; e < entries.length; e++) {
          var en = entries[e];
          for (var rrr = o.baseRow; rrr <= endRow; rrr++) {
            var pinfo = periodRows[rrr];
            if (!pinfo) continue;
            var key = [day, pinfo.period, en.code, en.name, en.teacher, en.room, en.type, en.weeks].join("|");
            if (seenLesson[key]) continue;
            seenLesson[key] = true;
            rawLessons.push({
              day: day, period: pinfo.period, startTime: pinfo.startTime, endTime: pinfo.endTime,
              code: en.code, name: en.name, teacher: en.teacher, room: en.room, type: en.type, weeks: en.weeks
            });
          }
        }
      }
    }
    // A full-term timetable can have several different courses in the same cell. Group by the
    // complete lesson identity first, then merge consecutive periods within each week-range group.
    var groups = {}, order = [];
    for (var rg = 0; rg < rawLessons.length; rg++) {
      var rl = rawLessons[rg];
      var gkey = [rl.day, rl.code, rl.name, rl.teacher, rl.room, rl.type, rl.weeks].join("|");
      if (!groups[gkey]) { groups[gkey] = []; order.push(gkey); }
      groups[gkey].push(rl);
    }
    var blocks = [];
    for (var gi = 0; gi < order.length; gi++) {
      var arr = groups[order[gi]];
      arr.sort(function (a, b) { return a.period - b.period; });
      var cur = null;
      for (var ai = 0; ai < arr.length; ai++) {
        var l = arr[ai];
        if (cur && cur.end + 1 === l.period && !(cur.end === 4 && l.period === 5)) {
          cur.end = l.period;
          if (l.endTime) cur.endTime = l.endTime;
        } else {
          cur = {
            day: l.day, start: l.period, end: l.period, startTime: l.startTime, endTime: l.endTime,
            code: l.code, name: l.name, teacher: l.teacher, room: l.room, type: l.type,
            weeks: l.weeks, activeWeeks: parseWeeks(l.weeks)
          };
          blocks.push(cur);
        }
      }
    }
    blocks.sort(function (a, b) {
      if (a.day !== b.day) return a.day - b.day;
      if (a.start !== b.start) return a.start - b.start;
      if (a.name !== b.name) return a.name < b.name ? -1 : 1;
      if (a.weeks !== b.weeks) return a.weeks < b.weeks ? -1 : 1;
      return 0;
    });

    var title = "";
    for (var dtitle = 0; dtitle < docs.length && !title; dtitle++) {
      var bodyText = docs[dtitle].body ? txt(docs[dtitle].body) : "";
      var mt = bodyText.match(/(20\d{2})\s*[-—–~]\s*(20\d{2})\s*学年第\s*([12一二])\s*学期/);
      if (mt) title = mt[1] + "-" + mt[2] + "学年第" + (mt[3] === "二" ? "2" : (mt[3] === "一" ? "1" : mt[3])) + "学期";
    }
    return JSON.stringify({status: blocks.length ? "OK" : "EMPTY", courses: blocks, title: title});
  } catch (e) {
    return JSON.stringify({status: "WAIT", hint: "LOADING", error: String(e)});
  }
})()
