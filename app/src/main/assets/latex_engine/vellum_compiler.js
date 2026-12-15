/* Vellum v2 Offline LaTeX AST Compiler, BibTeX Formatter, TikZ-SVG Engine & KaTeX Renderer */
(function () {
  "use strict";

  function escapeHtml(s) {
    return String(s)
      .replace(/&/g, "&amp;")
      .replace(/</g, "&lt;")
      .replace(/>/g, "&gt;")
      .replace(/"/g, "&quot;");
  }

  function stripComments(tex) {
    var lines = String(tex || "").replace(/\r\n/g, "\n").split("\n");
    var out = [];
    var inVerb = false;
    for (var i = 0; i < lines.length; i++) {
      var line = lines[i];
      if (/\\begin\{(verbatim|lstlisting)\}/.test(line)) inVerb = true;
      if (inVerb) {
        out.push(line);
        if (/\\end\{(verbatim|lstlisting)\}/.test(line)) inVerb = false;
        continue;
      }
      var res = "";
      for (var j = 0; j < line.length; j++) {
        if (line[j] === "%" && (j === 0 || line[j - 1] !== "\\")) {
          break;
        }
        res += line[j];
      }
      out.push(res);
    }
    return out.join("\n");
  }

  function extractBalanced(str, startIdx, openCh, closeCh) {
    if (!str || startIdx < 0 || startIdx >= str.length || str[startIdx] !== openCh) return null;
    var depth = 0;
    for (var i = startIdx; i < str.length; i++) {
      if (str[i] === "\\" && i + 1 < str.length) {
        i++;
        continue;
      }
      if (str[i] === openCh) depth++;
      else if (str[i] === closeCh) {
        depth--;
        if (depth === 0) {
          return { content: str.slice(startIdx + 1, i), end: i + 1 };
        }
      }
    }
    return { content: str.slice(startIdx + 1), end: str.length };
  }

  function skipSpaces(str, idx) {
    while (idx < str.length && (str[idx] === " " || str[idx] === "\t" || str[idx] === "\n")) idx++;
    return idx;
  }

  function parseBibtex(bibStr) {
    var entries = {};
    if (!bibStr || !bibStr.trim()) return entries;
    var re = /@(\w+)\s*\{\s*([^,\s]+)\s*,/g;
    var m;
    while ((m = re.exec(bibStr)) !== null) {
      var type = m[1].toLowerCase();
      var key = m[2].trim();
      var braceStart = bibStr.indexOf("{", m.index);
      var bal = extractBalanced(bibStr, braceStart, "{", "}");
      if (!bal) continue;
      var body = bal.content.slice(bal.content.indexOf(",") + 1);
      var fields = { _type: type, _key: key };
      var i = 0;
      while (i < body.length) {
        var fm = body.slice(i).match(/^\s*([a-zA-Z0-9_-]+)\s*=\s*/);
        if (!fm) { i++; continue; }
        var fname = fm[1].toLowerCase();
        i += fm[0].length;
        var val = "";
        if (body[i] === "{") {
          var vb = extractBalanced(body, i, "{", "}");
          if (vb) { val = vb.content; i = vb.end; }
        } else if (body[i] === '"') {
          var eq = body.indexOf('"', i + 1);
          if (eq !== -1) { val = body.slice(i + 1, eq); i = eq + 1; }
        } else {
          var nm = body.slice(i).match(/^[^,\n}]+/);
          if (nm) { val = nm[0]; i += nm[0].length; }
        }
        fields[fname] = val.replace(/\s+/g, " ").trim();
        var nextComma = body.indexOf(",", i);
        if (nextComma === -1) break;
        i = nextComma + 1;
      }
      entries[key] = fields;
      re.lastIndex = bal.end;
    }
    return entries;
  }

  function parsePreamble(preamble, extraMacros) {
    var meta = {
      docClass: "article",
      options: [],
      title: "",
      author: "",
      date: "",
      twoColumn: false,
      macros: Object.assign({
        "\\R": "\\mathbb{R}",
        "\\N": "\\mathbb{N}",
        "\\Z": "\\mathbb{Z}",
        "\\Q": "\\mathbb{Q}",
        "\\C": "\\mathbb{C}",
        "\\E": "\\mathbb{E}",
        "\\P": "\\mathbb{P}",
        "\\H": "\\mathcal{H}",
        "\\Var": "\\operatorname{Var}",
        "\\Cov": "\\operatorname{Cov}",
        "\\tr": "\\operatorname{tr}",
        "\\rank": "\\operatorname{rank}",
        "\\argmax": "\\operatorname*{arg\\,max}",
        "\\argmin": "\\operatorname*{arg\\,min}",
        "\\dd": "\\,\\mathrm{d}",
        "\\dv": "\\frac{\\mathrm{d}#1}{\\mathrm{d}#2}",
        "\\pdv": "\\frac{\\partial #1}{\\partial #2}",
        "\\abs": "\\left|#1\\right|",
        "\\norm": "\\left\\|#1\\right\\|",
        "\\set": "\\left\\{#1\\right\\}",
        "\\inner": "\\left\\langle #1, #2 \\right\\rangle",
        "\\ket": "\\left|#1\\right\\rangle",
        "\\bra": "\\left\\langle #1\\right|",
        "\\braket": "\\left\\langle #1 \\middle| #2 \\right\\rangle"
      }, extraMacros || {}),
      theorems: {
        theorem: { title: "Theorem", italic: true },
        lemma: { title: "Lemma", italic: true },
        proposition: { title: "Proposition", italic: true },
        corollary: { title: "Corollary", italic: true },
        conjecture: { title: "Conjecture", italic: true },
        claim: { title: "Claim", italic: true },
        axiom: { title: "Axiom", italic: true },
        definition: { title: "Definition", italic: false },
        example: { title: "Example", italic: false },
        remark: { title: "Remark", italic: false },
        note: { title: "Note", italic: false },
        exercise: { title: "Exercise", italic: false },
        problem: { title: "Problem", italic: false },
        solution: { title: "Solution", italic: false }
      }
    };

    var clsMatch = preamble.match(/\\documentclass(?:\[([^\]]*)\])?\{([^}]+)\}/);
    if (clsMatch) {
      meta.docClass = clsMatch[2].trim();
      if (clsMatch[1]) {
        meta.options = clsMatch[1].split(",").map(function (s) { return s.trim(); });
        if (meta.options.indexOf("twocolumn") !== -1) meta.twoColumn = true;
      }
    }

    function grabCmd(name) {
      var re = new RegExp("\\\\" + name + "\\s*\\{");
      var m = re.exec(preamble);
      if (!m) return "";
      var bal = extractBalanced(preamble, m.index + m[0].length - 1, "{", "}");
      return bal ? bal.content.trim() : "";
    }

    meta.title = grabCmd("title");
    meta.author = grabCmd("author");
    var rawDate = grabCmd("date");
    if (rawDate === "\\today") {
      meta.date = new Date().toLocaleDateString("en-US", { year: "numeric", month: "long", day: "numeric" });
    } else {
      meta.date = rawDate;
    }

    var ncRe = /\\(?:re|provide)?newcommand\*?\s*\{?(\\[a-zA-Z]+)\}?\s*(?:\[\s*\d+\s*\])?(?:\[[^\]]*\])?\s*\{/g;
    var m;
    while ((m = ncRe.exec(preamble)) !== null) {
      var bal = extractBalanced(preamble, m.index + m[0].length - 1, "{", "}");
      if (bal) {
        meta.macros[m[1]] = bal.content;
        ncRe.lastIndex = bal.end;
      }
    }

    var dmoRe = /\\DeclareMathOperator(\*?)\s*\{(\\[a-zA-Z]+)\}\s*\{/g;
    while ((m = dmoRe.exec(preamble)) !== null) {
      var bal = extractBalanced(preamble, m.index + m[0].length - 1, "{", "}");
      if (bal) {
        meta.macros[m[2]] = (m[1] === "*" ? "\\operatorname*{" : "\\operatorname{") + bal.content + "}";
        dmoRe.lastIndex = bal.end;
      }
    }

    var ntRe = /\\newtheorem\*?\s*\{([^}]+)\}(?:\[[^\]]*\])?\s*\{([^}]+)\}/g;
    while ((m = ntRe.exec(preamble)) !== null) {
      meta.theorems[m[1].trim()] = { title: m[2].trim(), italic: true };
    }

    return meta;
  }

  function renderKatex(math, displayMode, macros) {
    if (typeof katex === "undefined") {
      return '<span class="math-err">' + escapeHtml(math) + "</span>";
    }
    try {
      return katex.renderToString(math.trim(), {
        displayMode: displayMode,
        throwOnError: false,
        strict: false,
        trust: true,
        macros: Object.assign({}, macros)
      });
    } catch (e) {
      return '<span class="math-err">' + escapeHtml(math) + "</span>";
    }
  }

  function highlightCode(code) {
    var safe = escapeHtml(code);
    safe = safe.replace(/(#.*$|\/\/.*$)/gm, '<span class="code-com">$1</span>');
    safe = safe.replace(/(".*?"|'.*?')/g, '<span class="code-str">$1</span>');
    safe = safe.replace(/\b(\d+(?:\.\d+)?(?:e[+-]?\d+)?)\b/g, '<span class="code-num">$1</span>');
    safe = safe.replace(
      /\b(def|class|return|import|from|for|while|if|elif|else|in|not|and|or|fun|val|var|public|private|void|int|float|double|const|let|function|struct|true|false|null|None|async|await|yield)\b/g,
      '<span class="code-kw">$1</span>'
    );
    return safe;
  }

  var ACCENT_MAP = {
    "'": { a: "á", e: "é", i: "í", o: "ó", u: "ú", c: "ć", n: "ń", y: "ý", A: "Á", E: "É", I: "Í", O: "Ó", U: "Ú" },
    "`": { a: "à", e: "è", i: "ì", o: "ò", u: "ù", A: "À", E: "È", I: "Ì", O: "Ò", U: "Ù" },
    '"': { a: "ä", e: "ë", i: "ï", o: "ö", u: "ü", y: "ÿ", A: "Ä", E: "Ë", O: "Ö", U: "Ü" },
    "^": { a: "â", e: "ê", i: "î", o: "ô", u: "û", A: "Â", E: "Ê", O: "Ô", U: "Û" },
    "~": { a: "ã", n: "ñ", o: "õ", A: "Ã", N: "Ñ", O: "Õ" },
    "H": { o: "ő", u: "ű", O: "Ő", U: "Ű" },
    "c": { c: "ç", C: "Ç", s: "ş", S: "Ş" },
    "v": { c: "č", s: "š", z: "ž", C: "Č", S: "Š", Z: "Ž" }
  };

  function compileTikzToSvg(body, macros) {
    var scale = 46;
    var cmds = body.split(";").map(function (c) { return c.trim(); }).filter(Boolean);
    var coords = {};
    var primitives = [];
    var minX = 0, maxX = 4, minY = 0, maxY = 3;

    function track(x, y) {
      if (!isFinite(x) || !isFinite(y)) return;
      if (x < minX) minX = x;
      if (x > maxX) maxX = x;
      if (y < minY) minY = y;
      if (y > maxY) maxY = y;
    }

    function parsePoint(pt) {
      pt = pt.trim();
      if (coords[pt]) return coords[pt];
      var m = pt.match(/^(-?[\d.]+)\s*,\s*(-?[\d.]+)$/);
      if (m) {
        var x = parseFloat(m[1]), y = parseFloat(m[2]);
        track(x, y);
        return { x: x, y: y };
      }
      return { x: 0, y: 0 };
    }

    var colorMap = {
      red: "#E03E3E", blue: "#2578E8", green: "#229A48", orange: "#E88317",
      purple: "#9347DF", gray: "#8A8F98", black: "currentColor", teal: "#12939A",
      cyan: "#0EA5E9", magenta: "#D946EF", brown: "#A16207"
    };

    function parseStyle(optStr) {
      var opts = (optStr || "").split(",").map(function (s) { return s.trim(); });
      var style = { stroke: "currentColor", fill: "none", fillOpacity: 1, width: 1.4, dash: "", arrowEnd: false, arrowStart: false };
      opts.forEach(function (o) {
        if (colorMap[o]) style.stroke = colorMap[o];
        if (o.indexOf("fill=") === 0) {
          var c = o.slice(5).trim();
          var pct = c.match(/^([a-zA-Z]+)!(\d+)$/);
          if (pct) {
            style.fill = colorMap[pct[1]] || pct[1];
            style.fillOpacity = Math.max(0.08, Math.min(1, parseInt(pct[2], 10) / 100));
          } else {
            style.fill = colorMap[c] || c;
          }
        }
        if (o.indexOf("draw=") === 0) {
          var dc = o.slice(5).trim();
          style.stroke = colorMap[dc] || dc;
        }
        if (o.indexOf("opacity=") === 0) style.fillOpacity = parseFloat(o.slice(8)) || 1;
        if (o === "thick") style.width = 2.0;
        if (o === "very thick") style.width = 2.7;
        if (o === "ultra thick") style.width = 3.4;
        if (o === "thin") style.width = 0.9;
        if (o === "dashed") style.dash = "5,4";
        if (o === "dotted") style.dash = "1.5,3";
        if (o === "->" || o === "-stealth" || o === "-latex") style.arrowEnd = true;
        if (o === "<-") style.arrowStart = true;
        if (o === "<->") { style.arrowStart = true; style.arrowEnd = true; }
      });
      return style;
    }

    cmds.forEach(function (cmd) {
      var cm = cmd.match(/^\\coordinate\s*\(([^)]+)\)\s*at\s*\(([^)]+)\)/);
      if (cm) {
        coords[cm[1].trim()] = parsePoint(cm[2]);
        return;
      }
      var nm = cmd.match(/^\\node(?:\[([^\]]*)\])?\s*(?:\(([^)]+)\))?\s*at\s*\(([^)]+)\)\s*\{([\s\S]*)\}$/);
      if (nm) {
        var pt = parsePoint(nm[3]);
        if (nm[2]) coords[nm[2].trim()] = pt;
        primitives.push({ type: "node", pt: pt, opt: nm[1] || "", label: nm[4].trim() });
        return;
      }
      var dm = cmd.match(/^\\(draw|fill|filldraw)(?:\[([^\]]*)\])?\s+([\s\S]+)$/);
      if (dm) {
        var kind = dm[1];
        var st = parseStyle(dm[2]);
        if (kind === "fill") st.stroke = "none";
        if ((kind === "fill" || kind === "filldraw") && st.fill === "none") {
          st.fill = "rgba(37,120,232,0.16)";
        }
        var rest = dm[3];
        var gridM = rest.match(/^\(([^)]+)\)\s*grid\s*\(([^)]+)\)/);
        if (gridM) {
          primitives.push({ type: "grid", p1: parsePoint(gridM[1]), p2: parsePoint(gridM[2]), style: st });
          return;
        }
        var circM = rest.match(/^\(([^)]+)\)\s*circle\s*\(([^)]+)\)/);
        if (circM) {
          var r = parseFloat(circM[2]) || 1;
          var c = parsePoint(circM[1]);
          track(c.x - r, c.y - r);
          track(c.x + r, c.y + r);
          primitives.push({ type: "circle", c: c, r: r, style: st });
          return;
        }
        var ellM = rest.match(/^\(([^)]+)\)\s*ellipse\s*\(([^)]+)\s+and\s+([^)]+)\)/);
        if (ellM) {
          var rx = parseFloat(ellM[2]) || 1, ry = parseFloat(ellM[3]) || 0.6;
          var ec = parsePoint(ellM[1]);
          track(ec.x - rx, ec.y - ry);
          track(ec.x + rx, ec.y + ry);
          primitives.push({ type: "ellipse", c: ec, rx: rx, ry: ry, style: st });
          return;
        }
        var rectM = rest.match(/^\(([^)]+)\)\s*rectangle\s*\(([^)]+)\)/);
        if (rectM) {
          primitives.push({ type: "rect", p1: parsePoint(rectM[1]), p2: parsePoint(rectM[2]), style: st });
          return;
        }
        var bezM = rest.match(/^\(([^)]+)\)\s*\.\.\s*controls\s*\(([^)]+)\)(?:\s*and\s*\(([^)]+)\))?\s*\.\.\s*\(([^)]+)\)/);
        if (bezM) {
          primitives.push({
            type: "bezier",
            p1: parsePoint(bezM[1]),
            c1: parsePoint(bezM[2]),
            c2: bezM[3] ? parsePoint(bezM[3]) : parsePoint(bezM[2]),
            p2: parsePoint(bezM[4]),
            style: st
          });
          return;
        }
        var pts = [];
        var pre = /\(([^)]+)\)/g;
        var pm;
        while ((pm = pre.exec(rest)) !== null) {
          pts.push(parsePoint(pm[1]));
        }
        if (pts.length >= 2) {
          primitives.push({ type: "poly", pts: pts, cycle: /--\s*cycle/.test(rest), style: st });
        }
      }
    });

    var pad = 0.85;
    var w = Math.max(200, (maxX - minX + pad * 2) * scale);
    var h = Math.max(130, (maxY - minY + pad * 2) * scale);
    function sx(x) { return ((x - minX + pad) * scale).toFixed(1); }
    function sy(y) { return ((maxY - y + pad) * scale).toFixed(1); }

    var svg = [];
    svg.push('<svg class="tikz-svg" viewBox="0 0 ' + w.toFixed(0) + " " + h.toFixed(0) + '" width="' + Math.min(w, 540).toFixed(0) + '">');
    svg.push('<defs><marker id="v-arrow" markerWidth="8" markerHeight="8" refX="7" refY="3.5" orient="auto"><path d="M0,0 L8,3.5 L0,7 Z" fill="currentColor"/></marker><marker id="v-arrow-start" markerWidth="8" markerHeight="8" refX="1" refY="3.5" orient="auto"><path d="M8,0 L0,3.5 L8,7 Z" fill="currentColor"/></marker></defs>');

    primitives.forEach(function (p) {
      var st = p.style || {};
      var dashAttr = st.dash ? ' stroke-dasharray="' + st.dash + '"' : "";
      var opAttr = st.fillOpacity < 1 ? ' fill-opacity="' + st.fillOpacity + '"' : "";
      if (p.type === "grid") {
        for (var gx = Math.ceil(Math.min(p.p1.x, p.p2.x)); gx <= Math.floor(Math.max(p.p1.x, p.p2.x)); gx++) {
          svg.push('<line x1="' + sx(gx) + '" y1="' + sy(p.p1.y) + '" x2="' + sx(gx) + '" y2="' + sy(p.p2.y) + '" stroke="var(--rule)" stroke-width="0.7"/>');
        }
        for (var gy = Math.ceil(Math.min(p.p1.y, p.p2.y)); gy <= Math.floor(Math.max(p.p1.y, p.p2.y)); gy++) {
          svg.push('<line x1="' + sx(p.p1.x) + '" y1="' + sy(gy) + '" x2="' + sx(p.p2.x) + '" y2="' + sy(gy) + '" stroke="var(--rule)" stroke-width="0.7"/>');
        }
      } else if (p.type === "circle") {
        svg.push('<circle cx="' + sx(p.c.x) + '" cy="' + sy(p.c.y) + '" r="' + (p.r * scale).toFixed(1) + '" stroke="' + st.stroke + '" fill="' + st.fill + '"' + opAttr + ' stroke-width="' + st.width + '"' + dashAttr + "/>");
      } else if (p.type === "ellipse") {
        svg.push('<ellipse cx="' + sx(p.c.x) + '" cy="' + sy(p.c.y) + '" rx="' + (p.rx * scale).toFixed(1) + '" ry="' + (p.ry * scale).toFixed(1) + '" stroke="' + st.stroke + '" fill="' + st.fill + '"' + opAttr + ' stroke-width="' + st.width + '"' + dashAttr + "/>");
      } else if (p.type === "rect") {
        var rx = Math.min(parseFloat(sx(p.p1.x)), parseFloat(sx(p.p2.x)));
        var ry = Math.min(parseFloat(sy(p.p1.y)), parseFloat(sy(p.p2.y)));
        var rw = Math.abs(parseFloat(sx(p.p2.x)) - parseFloat(sx(p.p1.x)));
        var rh = Math.abs(parseFloat(sy(p.p2.y)) - parseFloat(sy(p.p1.y)));
        svg.push('<rect x="' + rx.toFixed(1) + '" y="' + ry.toFixed(1) + '" width="' + rw.toFixed(1) + '" height="' + rh.toFixed(1) + '" stroke="' + st.stroke + '" fill="' + st.fill + '"' + opAttr + ' stroke-width="' + st.width + '"' + dashAttr + "/>");
      } else if (p.type === "bezier") {
        var bd = "M" + sx(p.p1.x) + "," + sy(p.p1.y) + " C" + sx(p.c1.x) + "," + sy(p.c1.y) + " " + sx(p.c2.x) + "," + sy(p.c2.y) + " " + sx(p.p2.x) + "," + sy(p.p2.y);
        var bmk = (st.arrowEnd ? ' marker-end="url(#v-arrow)"' : "") + (st.arrowStart ? ' marker-start="url(#v-arrow-start)"' : "");
        svg.push('<path d="' + bd + '" stroke="' + st.stroke + '" fill="none" stroke-width="' + st.width + '"' + dashAttr + bmk + "/>");
      } else if (p.type === "poly") {
        var d = p.pts.map(function (pt, idx) { return (idx === 0 ? "M" : "L") + sx(pt.x) + "," + sy(pt.y); }).join(" ") + (p.cycle ? " Z" : "");
        var mk = (st.arrowEnd ? ' marker-end="url(#v-arrow)"' : "") + (st.arrowStart ? ' marker-start="url(#v-arrow-start)"' : "");
        svg.push('<path d="' + d + '" stroke="' + st.stroke + '" fill="' + (p.cycle ? st.fill : "none") + '"' + opAttr + ' stroke-width="' + st.width + '"' + dashAttr + mk + "/>");
      } else if (p.type === "node") {
        var isDraw = /draw/.test(p.opt);
        var cx = parseFloat(sx(p.pt.x));
        var cy = parseFloat(sy(p.pt.y));
        if (isDraw) {
          svg.push('<circle cx="' + cx.toFixed(1) + '" cy="' + cy.toFixed(1) + '" r="15" stroke="currentColor" fill="var(--paper-bg)" stroke-width="1.3"/>');
        }
        var dy = /above/.test(p.opt) ? -14 : (/below/.test(p.opt) ? 18 : 4);
        var dx = /right/.test(p.opt) ? 16 : (/left/.test(p.opt) ? -16 : 0);
        var rawLbl = p.label.trim();
        var isMathLbl = /^\$[\s\S]+\$$/.test(rawLbl);
        if (isMathLbl && typeof katex !== "undefined") {
          var mathHtml = renderKatex(rawLbl.slice(1, -1), false, macros);
          svg.push('<foreignObject x="' + (cx + dx - 54).toFixed(1) + '" y="' + (cy + dy - 16).toFixed(1) + '" width="108" height="32"><div xmlns="http://www.w3.org/1999/xhtml" style="display:flex;justify-content:center;align-items:center;height:100%;font-size:12px;color:var(--ink);">' + mathHtml + "</div></foreignObject>");
        } else {
          var cleanTxt = rawLbl.replace(/^\$|\$$/g, "");
          svg.push('<text x="' + (cx + dx).toFixed(1) + '" y="' + (cy + dy).toFixed(1) + '" text-anchor="middle" font-size="13" fill="currentColor" font-family="KaTeX_Main, serif">' + escapeHtml(cleanTxt) + "</text>");
        }
      }
    });

    svg.push("</svg>");
    return '<div class="tikz-wrap">' + svg.join("") + "</div>";
  }

  function splitListItems(innerBody) {
    var items = [];
    var depth = 0;
    var i = 0;
    var len = innerBody.length;
    var curStart = -1;
    var curLabel = null;

    while (i < len) {
      if (innerBody.slice(i, i + 7) === "\\begin{") {
        depth++;
        i += 7;
        continue;
      }
      if (innerBody.slice(i, i + 5) === "\\end{") {
        depth = Math.max(0, depth - 1);
        i += 5;
        continue;
      }
      if (depth === 0 && innerBody.slice(i, i + 5) === "\\item" && !/[a-zA-Z]/.test(innerBody[i + 5] || "")) {
        if (curStart !== -1) {
          items.push({ label: curLabel, body: innerBody.slice(curStart, i).trim() });
        }
        i += 5;
        while (i < len && (innerBody[i] === " " || innerBody[i] === "\t")) i++;
        curLabel = null;
        if (innerBody[i] === "[") {
          var lb = extractBalanced(innerBody, i, "[", "]");
          if (lb) { curLabel = lb.content; i = lb.end; }
        }
        curStart = i;
        continue;
      }
      i++;
    }
    if (curStart !== -1) {
      items.push({ label: curLabel, body: innerBody.slice(curStart).trim() });
    }
    return items;
  }

  function VellumCompiler() {}

  VellumCompiler.prototype.compile = function (source, opts) {
    opts = opts || {};
    var bibEntries = parseBibtex(opts.bibContent || "");
    var projectFiles = opts.projectFiles || {};
    var projectBaseUrl = opts.projectBaseUrl || "";
    var bibStyle = opts.bibStyle || "ieee";

    var expanded = String(source || "").replace(/\\(?:input|include)\{([^}]+)\}/g, function (_, name) {
      var key = name.trim();
      if (projectFiles[key]) return "\n" + projectFiles[key] + "\n";
      if (projectFiles[key + ".tex"]) return "\n" + projectFiles[key + ".tex"] + "\n";
      return "% Missing input: " + key;
    });

    var cleaned = stripComments(expanded);
    var hasDocEnv = /\\begin\{document\}/.test(cleaned);
    var preamble = "";
    var body = cleaned;
    var bodyStartLine = 0;

    if (hasDocEnv) {
      var docStartIdx = cleaned.indexOf("\\begin{document}");
      preamble = cleaned.slice(0, docStartIdx);
      bodyStartLine = cleaned.slice(0, docStartIdx).split("\n").length;
      var bodyEndIdx = cleaned.lastIndexOf("\\end{document}");
      body = cleaned.slice(docStartIdx + 16, bodyEndIdx !== -1 ? bodyEndIdx : cleaned.length);
    }

    var meta = parsePreamble(preamble, opts.userMacros);
    if (opts.columns === 2) meta.twoColumn = true;
    if (opts.columns === 1) meta.twoColumn = false;

    var state = {
      meta: meta,
      bibEntries: bibEntries,
      bibStyle: bibStyle,
      citedOrder: [],
      citedMap: {},
      labels: {},
      toc: [],
      footnotes: [],
      secCounters: [0, 0, 0, 0],
      eqCounter: 0,
      figCounter: 0,
      tabCounter: 0,
      thmCounter: 0,
      projectBaseUrl: projectBaseUrl
    };

    var scanCounters = [0, 0, 0, 0];
    var scanEq = 0, scanFig = 0, scanTab = 0, scanThm = 0;
    var lastAnchorNum = "";

    var scanRe = /\\(chapter|section|subsection|subsubsection)(\*?)\{|\\begin\{(equation|align|gather|figure|table|theorem|lemma|proposition|corollary|definition|conjecture|claim|example|problem)\}|\\label\{([^}]+)\}/g;
    var sm;
    while ((sm = scanRe.exec(body)) !== null) {
      if (sm[1]) {
        var star = sm[2] === "*";
        var hType = sm[1];
        var hBal = extractBalanced(body, sm.index + sm[0].length - 1, "{", "}");
        if (!star) {
          if (hType === "chapter") { scanCounters[0]++; scanCounters[1] = 0; scanCounters[2] = 0; scanCounters[3] = 0; lastAnchorNum = "" + scanCounters[0]; }
          else if (hType === "section") { scanCounters[1]++; scanCounters[2] = 0; scanCounters[3] = 0; lastAnchorNum = scanCounters[0] > 0 ? scanCounters[0] + "." + scanCounters[1] : "" + scanCounters[1]; }
          else if (hType === "subsection") { scanCounters[2]++; scanCounters[3] = 0; lastAnchorNum = (scanCounters[0] > 0 ? scanCounters[0] + "." : "") + scanCounters[1] + "." + scanCounters[2]; }
          else if (hType === "subsubsection") { scanCounters[3]++; lastAnchorNum = (scanCounters[0] > 0 ? scanCounters[0] + "." : "") + scanCounters[1] + "." + scanCounters[2] + "." + scanCounters[3]; }
        }
        if (hBal) scanRe.lastIndex = hBal.end;
      } else if (sm[3]) {
        var env = sm[3];
        if (env === "align" || env === "gather") {
          var endE = body.indexOf("\\end{" + env + "}", sm.index + sm[0].length);
          if (endE !== -1) {
            var envInner = body.slice(sm.index + sm[0].length, endE);
            var eqLines = envInner.split(/\\\\(?:\[[^\]]*\])?/);
            eqLines.forEach(function (el) {
              if (!el.trim()) return;
              if (!/\\(?:nonumber|notag)\b/.test(el)) {
                scanEq++;
                lastAnchorNum = "" + scanEq;
                var lm = el.match(/\\label\{([^}]+)\}/);
                if (lm) state.labels[lm[1].trim()] = lastAnchorNum;
              }
            });
            scanRe.lastIndex = endE + env.length + 6;
          }
        } else if (env === "equation") {
          scanEq++; lastAnchorNum = "" + scanEq;
        } else if (env === "figure") {
          scanFig++; lastAnchorNum = "" + scanFig;
        } else if (env === "table") {
          scanTab++; lastAnchorNum = "" + scanTab;
        } else {
          scanThm++; lastAnchorNum = "" + scanThm;
        }
      } else if (sm[4]) {
        state.labels[sm[4].trim()] = lastAnchorNum || "1";
      }
    }

    function registerCite(key) {
      key = key.trim();
      if (!state.citedMap[key]) {
        state.citedOrder.push(key);
        var entry = state.bibEntries[key];
        var num = state.citedOrder.length;
        if (state.bibStyle === "apa" && entry) {
          var authorLast = (entry.author || key).split(" and ")[0].split(",")[0].trim().split(" ").pop();
          state.citedMap[key] = authorLast + ", " + (entry.year || "n.d.");
        } else if (state.bibStyle === "alpha" && entry) {
          var initials = (entry.author || key).split(" and ")[0].split(" ").pop().slice(0, 3);
          var yr = (entry.year || "00").slice(-2);
          state.citedMap[key] = initials + yr;
        } else {
          state.citedMap[key] = "" + num;
        }
      }
      return state.citedMap[key];
    }

    function renderMathBlock(envName, innerBody) {
      var isStarred = envName.slice(-1) === "*";
      var baseEnv = envName.replace(/\*$/, "");
      var labelAnchors = "";
      var strippedLabels = innerBody.replace(/\\label\{([^}]+)\}/g, function (_, l) {
        labelAnchors += '<span id="lbl-' + escapeHtml(l.trim()) + '"></span>';
        return "";
      });

      if ((baseEnv === "align" || baseEnv === "gather") && !isStarred) {
        var rows = strippedLabels.split(/\\\\(?:\[[^\]]*\])?/);
        var taggedRows = rows.map(function (row) {
          var r = row.trim();
          if (!r) return "";
          if (/\\(?:nonumber|notag)\b/.test(r)) {
            return r.replace(/\\(?:nonumber|notag)\b/g, "");
          }
          state.eqCounter++;
          return r + " \\tag{" + state.eqCounter + "}";
        }).filter(Boolean);
        var katexInput = "\\begin{" + baseEnv + "*}\n" + taggedRows.join(" \\\\\n") + "\n\\end{" + baseEnv + "*}";
        return labelAnchors +
          '<div class="math-display-wrap" data-latex="' + escapeHtml(innerBody.trim()) + '">' +
          '<div class="math-display-inner">' + renderKatex(katexInput, true, state.meta.macros) + "</div></div>";
      }

      if (baseEnv === "equation") {
        var tagHtml = "";
        if (!isStarred && !/\\(?:nonumber|notag)\b/.test(strippedLabels)) {
          state.eqCounter++;
          tagHtml = '<span class="eq-tag">(' + state.eqCounter + ")</span>";
        }
        var cleanEq = strippedLabels.replace(/\\(?:nonumber|notag)\b/g, "");
        return labelAnchors +
          '<div class="math-display-wrap" data-latex="' + escapeHtml(cleanEq.trim()) + '">' +
          '<div class="math-display-inner">' + renderKatex(cleanEq, true, state.meta.macros) + "</div>" + tagHtml + "</div>";
      }

      var starredEnv = baseEnv + "*";
      var kInput = "\\begin{" + starredEnv + "}\n" + strippedLabels + "\n\\end{" + starredEnv + "}";
      return labelAnchors +
        '<div class="math-display-wrap" data-latex="' + escapeHtml(kInput) + '">' +
        '<div class="math-display-inner">' + renderKatex(kInput, true, state.meta.macros) + "</div></div>";
    }

    function renderInline(text) {
      if (!text) return "";
      var out = "";
      var i = 0;
      var len = text.length;

      while (i < len) {
        if (text[i] === "\\" && text[i + 1] === "[") {
          var endBracket = text.indexOf("\\]", i + 2);
          if (endBracket !== -1) {
            var dmContent = text.slice(i + 2, endBracket);
            out += '<div class="math-display-wrap" data-latex="' + escapeHtml(dmContent) + '"><div class="math-display-inner">' + renderKatex(dmContent, true, state.meta.macros) + "</div></div>";
            i = endBracket + 2;
            continue;
          }
        }
        if (text[i] === "\\" && text[i + 1] === "(") {
          var endParen = text.indexOf("\\)", i + 2);
          if (endParen !== -1) {
            var imContent = text.slice(i + 2, endParen);
            out += '<span class="math-inline" data-latex="' + escapeHtml(imContent) + '">' + renderKatex(imContent, false, state.meta.macros) + "</span>";
            i = endParen + 2;
            continue;
          }
        }
        if (text[i] === "$" && text[i + 1] === "$") {
          var endDD = text.indexOf("$$", i + 2);
          if (endDD !== -1) {
            var ddContent = text.slice(i + 2, endDD);
            out += '<div class="math-display-wrap" data-latex="' + escapeHtml(ddContent) + '"><div class="math-display-inner">' + renderKatex(ddContent, true, state.meta.macros) + "</div></div>";
            i = endDD + 2;
            continue;
          }
        }
        if (text[i] === "$" && (i === 0 || text[i - 1] !== "\\")) {
          var j = i + 1;
          while (j < len) {
            if (text[j] === "$" && text[j - 1] !== "\\") break;
            j++;
          }
          if (j < len) {
            var mContent = text.slice(i + 1, j);
            out += '<span class="math-inline" data-latex="' + escapeHtml(mContent) + '">' + renderKatex(mContent, false, state.meta.macros) + "</span>";
            i = j + 1;
            continue;
          }
        }

        if (text[i] === "\\") {
          if (text[i + 1] === "\\") {
            out += "<br/>";
            i += 2;
            if (text[i] === "[") {
              var skipOpt = extractBalanced(text, i, "[", "]");
              if (skipOpt) i = skipOpt.end;
            }
            continue;
          }
          var escChar = text[i + 1];
          if (ACCENT_MAP[escChar] && i + 2 < len) {
            var accCh = text[i + 2];
            if (accCh === "{" && i + 4 < len && text[i + 4] === "}") {
              var mapped = ACCENT_MAP[escChar][text[i + 3]];
              if (mapped) { out += mapped; i += 5; continue; }
            } else if (ACCENT_MAP[escChar][accCh]) {
              out += ACCENT_MAP[escChar][accCh];
              i += 3;
              continue;
            }
          }
          if (escChar && "$%&_#{}".indexOf(escChar) !== -1) {
            out += escapeHtml(escChar);
            i += 2;
            continue;
          }
          if (escChar === " " || escChar === "," || escChar === ";" || escChar === ":") {
            out += "&nbsp;";
            i += 2;
            continue;
          }
          if (escChar === "!" || escChar === "-") {
            i += 2;
            continue;
          }

          var cmdMatch = text.slice(i + 1).match(/^([a-zA-Z]+\*?)/);
          if (cmdMatch) {
            var cmd = cmdMatch[1];
            var nextPos = skipSpaces(text, i + 1 + cmd.length);

            if ((cmd === "H" || cmd === "c" || cmd === "v") && text[nextPos] === "{") {
              var ab = extractBalanced(text, nextPos, "{", "}");
              if (ab) {
                out += (ACCENT_MAP[cmd] && ACCENT_MAP[cmd][ab.content]) || escapeHtml(ab.content);
                i = ab.end;
                continue;
              }
            }
            if (cmd === "textbf" || cmd === "bf") {
              var b = extractBalanced(text, nextPos, "{", "}");
              if (b) { out += "<strong>" + renderInline(b.content) + "</strong>"; i = b.end; continue; }
            }
            if (cmd === "textit" || cmd === "emph" || cmd === "it") {
              var b = extractBalanced(text, nextPos, "{", "}");
              if (b) { out += "<em>" + renderInline(b.content) + "</em>"; i = b.end; continue; }
            }
            if (cmd === "underline") {
              var b = extractBalanced(text, nextPos, "{", "}");
              if (b) { out += "<u>" + renderInline(b.content) + "</u>"; i = b.end; continue; }
            }
            if (cmd === "texttt" || cmd === "verb") {
              var b = extractBalanced(text, nextPos, "{", "}");
              if (b) { out += '<code class="tex-tt">' + escapeHtml(b.content) + "</code>"; i = b.end; continue; }
            }
            if (cmd === "textsc") {
              var b = extractBalanced(text, nextPos, "{", "}");
              if (b) { out += '<span class="tex-sc">' + renderInline(b.content) + "</span>"; i = b.end; continue; }
            }
            if (cmd === "textcolor") {
              var c1 = extractBalanced(text, nextPos, "{", "}");
              var c2 = c1 ? extractBalanced(text, skipSpaces(text, c1.end), "{", "}") : null;
              if (c1 && c2) { out += '<span style="color:' + escapeHtml(c1.content) + '">' + renderInline(c2.content) + "</span>"; i = c2.end; continue; }
            }
            if (cmd === "colorbox") {
              var c1 = extractBalanced(text, nextPos, "{", "}");
              var c2 = c1 ? extractBalanced(text, skipSpaces(text, c1.end), "{", "}") : null;
              if (c1 && c2) { out += '<span style="background:' + escapeHtml(c1.content) + ';padding:1px 5px;border-radius:3px">' + renderInline(c2.content) + "</span>"; i = c2.end; continue; }
            }
            if (cmd === "href") {
              var u1 = extractBalanced(text, nextPos, "{", "}");
              var u2 = u1 ? extractBalanced(text, skipSpaces(text, u1.end), "{", "}") : null;
              if (u1 && u2) { out += '<a class="tex-link" href="#">' + renderInline(u2.content) + "</a>"; i = u2.end; continue; }
            }
            if (cmd === "url") {
              var u1 = extractBalanced(text, nextPos, "{", "}");
              if (u1) { out += '<code class="tex-tt">' + escapeHtml(u1.content) + "</code>"; i = u1.end; continue; }
            }
            if (cmd === "ref" || cmd === "eqref" || cmd === "cref") {
              var r1 = extractBalanced(text, nextPos, "{", "}");
              if (r1) {
                var val = state.labels[r1.content.trim()] || "??";
                var disp = cmd === "eqref" ? "(" + val + ")" : val;
                out += '<a class="tex-ref" href="#lbl-' + escapeHtml(r1.content.trim()) + '">' + escapeHtml(disp) + "</a>";
                i = r1.end;
                continue;
              }
            }
            if (cmd === "cite" || cmd === "citep" || cmd === "citet") {
              var optNote = "";
              if (text[nextPos] === "[") {
                var ob = extractBalanced(text, nextPos, "[", "]");
                if (ob) { optNote = ob.content; nextPos = skipSpaces(text, ob.end); }
              }
              var cb = extractBalanced(text, nextPos, "{", "}");
              if (cb) {
                var keys = cb.content.split(",").map(function (k) { return registerCite(k); });
                var joined = keys.join(", ") + (optNote ? ", " + optNote : "");
                out += '<a class="tex-cite" href="#bib-section">' + (state.bibStyle === "apa" ? "(" + escapeHtml(joined) + ")" : "[" + escapeHtml(joined) + "]") + "</a>";
                i = cb.end;
                continue;
              }
            }
            if (cmd === "footnote") {
              var fb = extractBalanced(text, nextPos, "{", "}");
              if (fb) {
                state.footnotes.push(renderInline(fb.content));
                var fnum = state.footnotes.length;
                out += '<span class="tex-fn-mark">' + fnum + "</span>";
                i = fb.end;
                continue;
              }
            }
            if (cmd === "label") {
              var lb = extractBalanced(text, nextPos, "{", "}");
              if (lb) {
                out += '<span id="lbl-' + escapeHtml(lb.content.trim()) + '"></span>';
                i = lb.end;
                continue;
              }
            }
            if (cmd === "includegraphics") {
              var imgStyle = "max-width:92%";
              if (text[nextPos] === "[") {
                var ib = extractBalanced(text, nextPos, "[", "]");
                if (ib) {
                  var wm = ib.content.match(/width\s*=\s*([\d.]+)\\(?:linewidth|textwidth)/);
                  if (wm) imgStyle = "width:" + Math.round(parseFloat(wm[1]) * 100) + "%";
                  nextPos = skipSpaces(text, ib.end);
                }
              }
              var pb = extractBalanced(text, nextPos, "{", "}");
              if (pb) {
                var relPath = pb.content.trim().replace(/^\.\//, "");
                var srcUrl = state.projectBaseUrl ? state.projectBaseUrl + relPath : relPath;
                out += '<img src="' + escapeHtml(srcUrl) + '" style="' + imgStyle + '" alt="' + escapeHtml(relPath) + '" />';
                i = pb.end;
                continue;
              }
            }
            if (cmd === "ce") {
              var ceb = extractBalanced(text, nextPos, "{", "}");
              if (ceb) {
                out += '<span class="math-inline">' + renderKatex("\\ce{" + ceb.content + "}", false, state.meta.macros) + "</span>";
                i = ceb.end;
                continue;
              }
            }
            if (cmd === "LaTeX") { out += "L<sup>A</sup>T<sub>E</sub>X"; i = nextPos; continue; }
            if (cmd === "TeX") { out += "T<sub>E</sub>X"; i = nextPos; continue; }
            if (cmd === "dots" || cmd === "ldots") { out += "&hellip;"; i = nextPos; continue; }
            if (cmd === "S") { out += "&sect;"; i = nextPos; continue; }
            if (cmd === "copyright") { out += "&copy;"; i = nextPos; continue; }
            if (cmd === "quad") { out += "&emsp;"; i = nextPos; continue; }
            if (cmd === "qquad") { out += "&emsp;&emsp;"; i = nextPos; continue; }
            if (cmd === "hfill") { out += '<span style="display:inline-block;width:2em"></span>'; i = nextPos; continue; }
            if (cmd === "today") { out += escapeHtml(new Date().toLocaleDateString("en-US", { year: "numeric", month: "long", day: "numeric" })); i = nextPos; continue; }
            if (cmd === "noindent" || cmd === "centering" || cmd === "bigskip" || cmd === "medskip" || cmd === "smallskip" || cmd === "vspace" || cmd === "hspace") {
              if (text[nextPos] === "{") {
                var sk = extractBalanced(text, nextPos, "{", "}");
                if (sk) { i = sk.end; continue; }
              }
              i = nextPos;
              continue;
            }
            i = nextPos;
            continue;
          }
        }

        if (!hasDocEnv) {
          if (text.slice(i, i + 2) === "**") {
            var eb = text.indexOf("**", i + 2);
            if (eb !== -1) { out += "<strong>" + renderInline(text.slice(i + 2, eb)) + "</strong>"; i = eb + 2; continue; }
          }
          if (text[i] === "`") {
            var ec = text.indexOf("`", i + 1);
            if (ec !== -1) { out += '<code class="tex-tt">' + escapeHtml(text.slice(i + 1, ec)) + "</code>"; i = ec + 1; continue; }
          }
        }

        if (text.slice(i, i + 3) === "---") { out += "&mdash;"; i += 3; continue; }
        if (text.slice(i, i + 2) === "--") { out += "&ndash;"; i += 2; continue; }
        if (text.slice(i, i + 2) === "``") { out += "&ldquo;"; i += 2; continue; }
        if (text.slice(i, i + 2) === "''") { out += "&rdquo;"; i += 2; continue; }
        if (text[i] === "~") { out += "&nbsp;"; i++; continue; }

        out += escapeHtml(text[i]);
        i++;
      }
      return out;
    }

    function renderTabular(spec, content) {
      var colAligns = [];
      var vLeft = [], vRight = [];
      for (var k = 0; k < spec.length; k++) {
        var ch = spec[k];
        if (ch === "|") {
          if (colAligns.length === 0) vLeft[0] = true;
          else vRight[colAligns.length - 1] = true;
        } else if (ch === "l" || ch === "c" || ch === "r" || ch === "p" || ch === "X") {
          colAligns.push(ch === "c" ? "center" : (ch === "r" ? "right" : "left"));
          if (ch === "p" && spec[k + 1] === "{") {
            var pb = extractBalanced(spec, k + 1, "{", "}");
            if (pb) k = pb.end - 1;
          }
        }
      }

      var rawRows = content.split(/\\\\(?:\[[^\]]*\])?/);
      var html = ['<div class="tex-table-wrap"><table class="tex-table">'];
      var pendingRule = "";

      for (var r = 0; r < rawRows.length; r++) {
        var row = rawRows[r].trim();
        if (!row) continue;
        row = row.replace(/\\(?:cline|cmidrule)(?:\([^)]*\))?\{[^}]*\}/g, "").trim();
        if (/\\toprule/.test(row)) { pendingRule = "rule-top"; row = row.replace(/\\toprule/g, "").trim(); }
        if (/\\midrule/.test(row)) { pendingRule = "rule-mid"; row = row.replace(/\\midrule/g, "").trim(); }
        if (/\\bottomrule/.test(row)) {
          row = row.replace(/\\bottomrule/g, "").trim();
          if (!row) {
            if (html.length > 1) html[html.length - 1] = html[html.length - 1].replace('<tr class="', '<tr class="rule-bottom ');
            continue;
          }
        }
        if (/\\hline/.test(row)) {
          pendingRule = pendingRule || "rule-hline";
          row = row.replace(/\\hline/g, "").trim();
          if (!row) {
            if (html.length > 1) html[html.length - 1] = html[html.length - 1].replace('<tr class="', '<tr class="rule-bottom ');
            continue;
          }
        }
        if (!row) continue;

        var cells = [];
        var cur = "";
        for (var ci = 0; ci < row.length; ci++) {
          if (row[ci] === "&" && (ci === 0 || row[ci - 1] !== "\\")) {
            cells.push(cur.trim());
            cur = "";
          } else {
            cur += row[ci];
          }
        }
        cells.push(cur.trim());

        var rowHtml = '<tr class="' + pendingRule + '">';
        pendingRule = "";
        var curCol = 0;
        for (var c = 0; c < cells.length; c++) {
          var cell = cells[c];
          var colspan = 1;
          var align = colAligns[curCol] || "left";
          if (cell.indexOf("\\multicolumn") === 0) {
            var m1 = extractBalanced(cell, cell.indexOf("{"), "{", "}");
            var m2 = m1 ? extractBalanced(cell, skipSpaces(cell, m1.end), "{", "}") : null;
            var m3 = m2 ? extractBalanced(cell, skipSpaces(cell, m2.end), "{", "}") : null;
            if (m1 && m2 && m3) {
              colspan = parseInt(m1.content, 10) || 1;
              if (m2.content.indexOf("c") !== -1) align = "center";
              else if (m2.content.indexOf("r") !== -1) align = "right";
              cell = m3.content;
            }
          }
          var cls = (vLeft[curCol] ? "vl " : "") + (vRight[curCol + colspan - 1] ? "vr" : "");
          rowHtml += '<td colspan="' + colspan + '" class="' + cls + '" style="text-align:' + align + '">' + renderInline(cell) + "</td>";
          curCol += colspan;
        }
        rowHtml += "</tr>";
        html.push(rowHtml);
      }

      html.push("</table></div>");
      return html.join("");
    }

    function renderBlocks(text, lineOffset, inlineFirst) {
      var htmlParts = [];
      var pos = 0;
      var len = text.length;

      function lineAt(idx) {
        return lineOffset + text.slice(0, idx).split("\n").length - 1;
      }

      function emitBlock(contentHtml, startIdx) {
        if (!contentHtml) return;
        var ln = lineAt(startIdx);
        htmlParts.push('<div class="tex-block" data-line="' + ln + '">' + contentHtml + "</div>");
      }

      function flushProse(chunk, startIdx) {
        var paras = chunk.split(/\n\s*\n+/);
        var cursor = startIdx;
        for (var p = 0; p < paras.length; p++) {
          var para = paras[p].trim();
          if (!para) { cursor += paras[p].length + 2; continue; }

          if (!hasDocEnv && /^#{1,3}\s+/.test(para)) {
            var hm = para.match(/^(#{1,3})\s+([\s\S]+)$/);
            var lvl = hm[1].length;
            var tag = lvl === 1 ? "h2" : (lvl === 2 ? "h3" : "h4");
            var cls = lvl === 1 ? "tex-section" : (lvl === 2 ? "tex-subsection" : "tex-subsubsection");
            emitBlock("<" + tag + ' class="' + cls + '">' + renderInline(hm[2]) + "</" + tag + ">", cursor);
            cursor += paras[p].length + 2;
            continue;
          }

          if (!hasDocEnv && /^[-*]\s+/.test(para)) {
            var items = para.split(/\n/).filter(function (l) { return /^[-*]\s+/.test(l.trim()); });
            var liHtml = items.map(function (it) { return "<li>" + renderInline(it.trim().replace(/^[-*]\s+/, "")) + "</li>"; }).join("");
            emitBlock('<ul class="tex-list">' + liHtml + "</ul>", cursor);
            cursor += paras[p].length + 2;
            continue;
          }

          var renderedP = renderInline(para.replace(/\n/g, " "));
          if (inlineFirst && htmlParts.length === 0 && p === 0) {
            htmlParts.push('<span class="inline-lead">' + renderedP + "</span>");
          } else {
            emitBlock('<p class="tex-para">' + renderedP + "</p>", cursor);
          }
          cursor += paras[p].length + 2;
        }
      }

      var tokenRe = /\\begin\{([a-zA-Z0-9*]+)\}|\\(part|chapter|section|subsection|subsubsection)(\*?)\{|\\(maketitle|tableofcontents|newpage|clearpage|pagebreak)\b|\\\[|\$\$/g;
      var tm;

      while ((tm = tokenRe.exec(text)) !== null) {
        if (tm.index > pos) {
          flushProse(text.slice(pos, tm.index), pos);
        }

        var startIdx = tm.index;

        if (tm[0] === "\\[" || tm[0] === "$$") {
          var closeTok = tm[0] === "\\[" ? "\\]" : "$$";
          var closeIdx = text.indexOf(closeTok, startIdx + 2);
          if (closeIdx === -1) closeIdx = len;
          var mathStr = text.slice(startIdx + 2, closeIdx);
          emitBlock(
            '<div class="math-display-wrap" data-latex="' + escapeHtml(mathStr) + '"><div class="math-display-inner">' +
            renderKatex(mathStr, true, state.meta.macros) + "</div></div>",
            startIdx
          );
          pos = closeIdx + 2;
          tokenRe.lastIndex = pos;
          continue;
        }

        if (tm[4]) {
          var solo = tm[4];
          if (solo === "maketitle") {
            var hdr = '<div class="doc-header">';
            if (state.meta.title) hdr += '<div class="doc-title">' + renderInline(state.meta.title) + "</div>";
            if (state.meta.author) hdr += '<div class="doc-author">' + renderInline(state.meta.author) + "</div>";
            if (state.meta.date) hdr += '<div class="doc-date">' + renderInline(state.meta.date) + "</div>";
            hdr += "</div>";
            emitBlock(hdr, startIdx);
          } else if (solo === "tableofcontents") {
            emitBlock("<!--TOC_PLACEHOLDER-->", startIdx);
          } else {
            emitBlock('<hr class="page-break-marker" />', startIdx);
          }
          pos = tm.index + tm[0].length;
          tokenRe.lastIndex = pos;
          continue;
        }

        if (tm[2]) {
          var hCmd = tm[2];
          var isStar = tm[3] === "*";
          var hBal = extractBalanced(text, tm.index + tm[0].length - 1, "{", "}");
          var hTitle = hBal ? hBal.content : "";
          var numStr = "";
          var lvlNum = 1;
          if (!isStar) {
            if (hCmd === "chapter") { state.secCounters[0]++; state.secCounters[1] = 0; state.secCounters[2] = 0; state.secCounters[3] = 0; numStr = "" + state.secCounters[0]; lvlNum = 1; }
            else if (hCmd === "section") { state.secCounters[1]++; state.secCounters[2] = 0; state.secCounters[3] = 0; numStr = (state.secCounters[0] > 0 ? state.secCounters[0] + "." : "") + state.secCounters[1]; lvlNum = 1; }
            else if (hCmd === "subsection") { state.secCounters[2]++; state.secCounters[3] = 0; numStr = (state.secCounters[0] > 0 ? state.secCounters[0] + "." : "") + state.secCounters[1] + "." + state.secCounters[2]; lvlNum = 2; }
            else if (hCmd === "subsubsection") { state.secCounters[3]++; numStr = (state.secCounters[0] > 0 ? state.secCounters[0] + "." : "") + state.secCounters[1] + "." + state.secCounters[2] + "." + state.secCounters[3]; lvlNum = 3; }
            state.toc.push({ num: numStr, title: hTitle, level: lvlNum });
          }
          var hTag = hCmd === "part" || hCmd === "chapter" ? "h1" : (hCmd === "section" ? "h2" : (hCmd === "subsection" ? "h3" : "h4"));
          var numHtml = numStr ? '<span class="sec-num">' + numStr + "</span>" : "";
          emitBlock("<" + hTag + ' class="tex-' + hCmd + '">' + numHtml + renderInline(hTitle) + "</" + hTag + ">", startIdx);
          pos = hBal ? hBal.end : tm.index + tm[0].length;
          tokenRe.lastIndex = pos;
          continue;
        }

        if (tm[1]) {
          var envName = tm[1];
          var endTag = "\\end{" + envName + "}";
          var beginTag = "\\begin{" + envName + "}";
          var depth = 1;
          var searchPos = tm.index + tm[0].length;
          var endIdx = -1;
          while (depth > 0 && searchPos < len) {
            var nextB = text.indexOf(beginTag, searchPos);
            var nextE = text.indexOf(endTag, searchPos);
            if (nextE === -1) break;
            if (nextB !== -1 && nextB < nextE) {
              depth++;
              searchPos = nextB + beginTag.length;
            } else {
              depth--;
              if (depth === 0) endIdx = nextE;
              searchPos = nextE + endTag.length;
            }
          }
          var innerStart = tm.index + tm[0].length;
          var innerBody = endIdx !== -1 ? text.slice(innerStart, endIdx) : text.slice(innerStart);
          var envEndPos = endIdx !== -1 ? endIdx + endTag.length : len;

          if (/^(equation|align|alignat|gather|multline|flalign|split)\*?$/.test(envName)) {
            emitBlock(renderMathBlock(envName, innerBody), startIdx);
          } else if (envName === "abstract") {
            emitBlock('<div class="doc-abstract"><div class="doc-abstract-title">Abstract</div>' + renderBlocks(innerBody.trim(), lineAt(innerStart), false) + "</div>", startIdx);
          } else if (envName === "itemize" || envName === "enumerate") {
            var tagL = envName === "itemize" ? "ul" : "ol";
            var parsedItems = splitListItems(innerBody);
            var lis = parsedItems.map(function (it) {
              return "<li>" + renderBlocks(it.body, lineAt(innerStart), true) + "</li>";
            }).join("");
            emitBlock("<" + tagL + ' class="tex-list">' + lis + "</" + tagL + ">", startIdx);
          } else if (envName === "description") {
            var dItems = splitListItems(innerBody);
            var dRows = dItems.map(function (it) {
              var dt = it.label ? "<dt>" + renderInline(it.label) + "</dt>" : "";
              return '<div class="desc-row">' + dt + "<dd>" + renderBlocks(it.body, lineAt(innerStart), true) + "</dd></div>";
            }).join("");
            emitBlock('<dl class="tex-desc">' + dRows + "</dl>", startIdx);
          } else if (envName === "tabular") {
            var tTrim = innerBody.trim();
            var tSpec = "lll";
            var tBody = tTrim;
            if (tTrim[0] === "{") {
              var sb = extractBalanced(tTrim, 0, "{", "}");
              if (sb) { tSpec = sb.content; tBody = tTrim.slice(sb.end); }
            }
            emitBlock(renderTabular(tSpec, tBody), startIdx);
          } else if (envName === "table" || envName === "figure") {
            var isFig = envName === "figure";
            var fBody = innerBody.replace(/^\s*\[[^\]]*\]/, "");
            var capText = "";
            var lblHtml = "";
            fBody = fBody.replace(/\\label\{([^}]+)\}/g, function (_, l) {
              lblHtml += '<span id="lbl-' + escapeHtml(l.trim()) + '"></span>';
              return "";
            });
            var capIdx = fBody.indexOf("\\caption");
            if (capIdx !== -1) {
              var cb = extractBalanced(fBody, fBody.indexOf("{", capIdx), "{", "}");
              if (cb) {
                capText = cb.content;
                fBody = fBody.slice(0, capIdx) + fBody.slice(cb.end);
              }
            }
            var numF = isFig ? ++state.figCounter : ++state.tabCounter;
            var capHtml = capText ? '<figcaption class="tex-caption"><strong>' + (isFig ? "Figure " : "Table ") + numF + ":</strong> " + renderInline(capText) + "</figcaption>" : "";
            emitBlock(lblHtml + '<figure class="tex-figure">' + renderBlocks(fBody.trim(), lineAt(innerStart), false) + capHtml + "</figure>", startIdx);
          } else if (envName === "proof") {
            var pTitle = "Proof";
            var pBody = innerBody.trim();
            if (pBody[0] === "[") {
              var pb = extractBalanced(pBody, 0, "[", "]");
              if (pb) { pTitle = pb.content; pBody = pBody.slice(pb.end).trim(); }
            }
            emitBlock(
              '<div class="tex-proof"><span class="proof-head">' + renderInline(pTitle) + '.</span> ' +
              renderBlocks(pBody, lineAt(innerStart), true) +
              '<span class="qed-box">&#9633;</span><div style="clear:both"></div></div>',
              startIdx
            );
          } else if (envName === "tcolorbox" || envName === "callout" || envName === "mdframed") {
            var boxTitle = "";
            var boxBody = innerBody.trim();
            if (boxBody[0] === "[") {
              var bb = extractBalanced(boxBody, 0, "[", "]");
              if (bb) {
                var tmBox = bb.content.match(/title\s*=\s*(?:\{([^}]+)\}|([^,\]]+))/);
                if (tmBox) boxTitle = (tmBox[1] || tmBox[2] || "").trim();
                boxBody = boxBody.slice(bb.end).trim();
              }
            }
            emitBlock(
              '<div class="tex-callout">' + (boxTitle ? '<div class="callout-title">' + renderInline(boxTitle) + "</div>" : "") +
              renderBlocks(boxBody, lineAt(innerStart), false) + "</div>",
              startIdx
            );
          } else if (state.meta.theorems[envName]) {
            var thmDef = state.meta.theorems[envName];
            state.thmCounter++;
            var thmOpt = "";
            var thmBody = innerBody.trim();
            if (thmBody[0] === "[") {
              var ob = extractBalanced(thmBody, 0, "[", "]");
              if (ob) { thmOpt = " (" + renderInline(ob.content) + ")"; thmBody = thmBody.slice(ob.end).trim(); }
            }
            var thmLbl = "";
            thmBody = thmBody.replace(/\\label\{([^}]+)\}/g, function (_, l) {
              thmLbl += '<span id="lbl-' + escapeHtml(l.trim()) + '"></span>';
              return "";
            });
            emitBlock(
              thmLbl + '<div class="tex-theorem ' + (thmDef.italic ? "style-italic" : "") + '"><span class="thm-head">' +
              escapeHtml(thmDef.title) + " " + state.thmCounter + thmOpt + '.</span><span class="thm-body">' +
              renderBlocks(thmBody, lineAt(innerStart), true) + "</span></div>",
              startIdx
            );
          } else if (envName === "quote" || envName === "quotation") {
            emitBlock('<blockquote class="tex-quote">' + renderBlocks(innerBody.trim(), lineAt(innerStart), true) + "</blockquote>", startIdx);
          } else if (envName === "center") {
            emitBlock('<div class="tex-center">' + renderBlocks(innerBody.trim(), lineAt(innerStart), false) + "</div>", startIdx);
          } else if (envName === "multicols") {
            var mcBody = innerBody.replace(/^\s*\{[^}]*\}/, "").trim();
            emitBlock('<div class="tex-multicols">' + renderBlocks(mcBody, lineAt(innerStart), false) + "</div>", startIdx);
          } else if (envName === "verbatim" || envName === "lstlisting") {
            var codeText = innerBody.replace(/^\s*\[[^\]]*\]/, "").replace(/^\n/, "").replace(/\n$/, "");
            emitBlock('<pre class="tex-code">' + (envName === "lstlisting" ? highlightCode(codeText) : escapeHtml(codeText)) + "</pre>", startIdx);
          } else if (envName === "tikzpicture") {
            var tBody2 = innerBody.replace(/^\s*\[[^\]]*\]/, "");
            emitBlock(compileTikzToSvg(tBody2, state.meta.macros), startIdx);
          } else if (envName === "frame") {
            var frBody = innerBody.trim();
            var frTitle = "";
            var ftIdx = frBody.indexOf("\\frametitle");
            if (ftIdx !== -1) {
              var ftb = extractBalanced(frBody, frBody.indexOf("{", ftIdx), "{", "}");
              if (ftb) { frTitle = ftb.content; frBody = frBody.slice(0, ftIdx) + frBody.slice(ftb.end); }
            } else if (frBody[0] === "{") {
              var fb2 = extractBalanced(frBody, 0, "{", "}");
              if (fb2) { frTitle = fb2.content; frBody = frBody.slice(fb2.end); }
            }
            emitBlock(
              '<div class="vellum-slide">' + (frTitle ? '<div class="slide-title">' + renderInline(frTitle) + "</div>" : "") +
              renderBlocks(frBody.trim(), lineAt(innerStart), false) + "</div>",
              startIdx
            );
          } else {
            emitBlock(renderBlocks(innerBody.trim(), lineAt(innerStart), false), startIdx);
          }

          pos = envEndPos;
          tokenRe.lastIndex = pos;
          continue;
        }
      }

      if (pos < len) {
        flushProse(text.slice(pos), pos);
      }
      return htmlParts.join("\n");
    }

    var renderedBody = renderBlocks(body, bodyStartLine, false);

    if (renderedBody.indexOf("<!--TOC_PLACEHOLDER-->") !== -1) {
      var tocHtml = '<div class="doc-toc"><div class="doc-toc-title">Contents</div>' +
        state.toc.map(function (t) {
          return '<div class="doc-toc-item lvl-' + t.level + '"><span>' + escapeHtml(t.num) + " &nbsp; " + renderInline(t.title) + "</span></div>";
        }).join("") + "</div>";
      renderedBody = renderedBody.replace("<!--TOC_PLACEHOLDER-->", tocHtml);
    }

    if (state.footnotes.length > 0) {
      renderedBody += '<div class="doc-footnotes">' +
        state.footnotes.map(function (fn, idx) {
          return '<div class="fn-row"><sup>' + (idx + 1) + "</sup> " + fn + "</div>";
        }).join("") + "</div>";
    }

    if (state.citedOrder.length > 0) {
      var bibHtml = '<div id="bib-section" class="doc-bibliography"><div class="doc-bib-title">References</div>';
      state.citedOrder.forEach(function (key) {
        var entry = state.bibEntries[key];
        var label = state.bibStyle === "apa" ? "" : "[" + state.citedMap[key] + "]";
        var text = entry
          ? renderInline(entry.author || "Unknown Author") + ". " +
            "<em>" + renderInline(entry.title || key) + "</em>. " +
            (entry.journal ? renderInline(entry.journal) + ", " : (entry.booktitle ? "In " + renderInline(entry.booktitle) + ", " : "")) +
            (entry.year ? escapeHtml(entry.year) + "." : "")
          : "<em>Missing BibTeX entry: " + escapeHtml(key) + "</em>";
        bibHtml += '<div class="bib-item">' + (label ? '<div class="bib-key">' + escapeHtml(label) + "</div>" : "") + "<div>" + text + "</div></div>";
      });
      bibHtml += "</div>";
      renderedBody += bibHtml;
    }

    var isSlideMode = meta.docClass === "beamer" || opts.paperSize === "SLIDE_16_9";

    return {
      html: renderedBody,
      twoColumn: meta.twoColumn,
      isSlideMode: isSlideMode,
      macros: meta.macros
    };
  };

  window.VellumCompiler = new VellumCompiler();
})();
