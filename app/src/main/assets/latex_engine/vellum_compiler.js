/* Vellum Offline LaTeX AST Compiler, BibTeX Formatter, TikZ-SVG Engine & KaTeX Renderer */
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
    var lines = tex.split("\n");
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

  function parseBibtex(bibStr) {
    var entries = {};
    if (!bibStr || !bibStr.trim()) return entries;
    var re = /@(\w+)\s*\{\s*([^,\s]+)\s*,([\s\S]*?)\n\s*\}(?=\s*@|\s*$)/g;
    var m;
    while ((m = re.exec(bibStr + "\n")) !== null) {
      var type = m[1].toLowerCase();
      var key = m[2].trim();
      var body = m[3];
      var fields = { _type: type, _key: key };
      var fre = /(\w+)\s*=\s*(?:\{((?:[^{}]|\{[^{}]*\})*)\}|"([^"]*)"|(\d+))/g;
      var fm;
      while ((fm = fre.exec(body)) !== null) {
        fields[fm[1].toLowerCase()] = (fm[2] || fm[3] || fm[4] || "").replace(/\s+/g, " ").trim();
      }
      entries[key] = fields;
    }
    return entries;
  }

  function extractBalanced(str, startIdx, openCh, closeCh) {
    if (str[startIdx] !== openCh) return null;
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
        "\\Var": "\\operatorname{Var}",
        "\\Cov": "\\operatorname{Cov}",
        "\\dd": "\\,\\mathrm{d}",
        "\\dv": "\\frac{\\mathrm{d}#1}{\\mathrm{d}#2}",
        "\\pdv": "\\frac{\\partial #1}{\\partial #2}",
        "\\abs": "\\left|#1\\right|",
        "\\norm": "\\left\\|#1\\right\\|",
        "\\set": "\\left\\{#1\\right\\}",
        "\\inner": "\\left\\langle #1, #2 \\right\\rangle"
      }, extraMacros || {}),
      theorems: {
        theorem: { title: "Theorem", italic: true },
        lemma: { title: "Lemma", italic: true },
        proposition: { title: "Proposition", italic: true },
        corollary: { title: "Corollary", italic: true },
        conjecture: { title: "Conjecture", italic: true },
        definition: { title: "Definition", italic: false },
        example: { title: "Example", italic: false },
        remark: { title: "Remark", italic: false },
        exercise: { title: "Exercise", italic: false },
        problem: { title: "Problem", italic: false },
        solution: { title: "Solution", italic: false },
        claim: { title: "Claim", italic: true }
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
      var idx = preamble.indexOf("\\" + name);
      if (idx === -1) return "";
      var bIdx = preamble.indexOf("{", idx);
      if (bIdx === -1) return "";
      var bal = extractBalanced(preamble, bIdx, "{", "}");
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

    // Parse \newcommand & \renewcommand
    var ncRe = /\\(?:re)?newcommand\*?\s*\{?(\\[a-zA-Z]+)\}?\s*(?:\[\d+\])?\s*\{/g;
    var m;
    while ((m = ncRe.exec(preamble)) !== null) {
      var bal = extractBalanced(preamble, m.index + m[0].length - 1, "{", "}");
      if (bal) {
        meta.macros[m[1]] = bal.content;
      }
    }

    // Parse \DeclareMathOperator
    var dmoRe = /\\DeclareMathOperator\*?\s*\{(\\[a-zA-Z]+)\}\s*\{([^}]+)\}/g;
    while ((m = dmoRe.exec(preamble)) !== null) {
      meta.macros[m[1]] = "\\operatorname{" + m[2] + "}";
    }

    // Parse \newtheorem
    var ntRe = /\\newtheorem\*?\s*\{([^}]+)\}(?:\[[^\]]*\])?\{([^}]+)\}/g;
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
    safe = safe.replace(/\b(\d+(?:\.\d+)?)\b/g, '<span class="code-num">$1</span>');
    safe = safe.replace(
      /\b(def|class|return|import|from|for|while|if|elif|else|in|not|and|or|fun|val|var|public|private|void|int|float|double|const|let|function|struct|true|false|null|None)\b/g,
      '<span class="code-kw">$1</span>'
    );
    return safe;
  }

  function compileTikzToSvg(body, macros) {
    var scale = 42;
    var cmds = body.split(";").map(function (c) { return c.trim(); }).filter(Boolean);
    var coords = {};
    var primitives = [];
    var minX = 0, maxX = 4, minY = 0, maxY = 3;

    function track(x, y) {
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
      red: "#D93025", blue: "#0066CC", green: "#188038", orange: "#E37400",
      purple: "#8430CE", gray: "#70757A", black: "currentColor", teal: "#007B83"
    };

    function parseStyle(optStr) {
      var opts = (optStr || "").split(",").map(function (s) { return s.trim(); });
      var style = { stroke: "currentColor", fill: "none", width: 1.4, dash: "", arrowEnd: false, arrowStart: false };
      opts.forEach(function (o) {
        if (colorMap[o]) style.stroke = colorMap[o];
        if (o.indexOf("fill=") === 0) {
          var c = o.slice(5).trim();
          style.fill = colorMap[c] || c;
        }
        if (o.indexOf("draw=") === 0) {
          var dc = o.slice(5).trim();
          style.stroke = colorMap[dc] || dc;
        }
        if (o === "thick") style.width = 2.1;
        if (o === "very thick") style.width = 2.8;
        if (o === "thin") style.width = 0.9;
        if (o === "dashed") style.dash = "5,4";
        if (o === "dotted") style.dash = "1.5,3";
        if (o === "->" || o === "-stealth" || o === "-latex") style.arrowEnd = true;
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
        if (kind === "fill" || kind === "filldraw") {
          if (st.fill === "none") st.fill = "rgba(0,102,204,0.16)";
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
        var rectM = rest.match(/^\(([^)]+)\)\s*rectangle\s*\(([^)]+)\)/);
        if (rectM) {
          primitives.push({ type: "rect", p1: parsePoint(rectM[1]), p2: parsePoint(rectM[2]), style: st });
          return;
        }
        // Polyline / edges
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

    var pad = 0.8;
    var w = Math.max(180, (maxX - minX + pad * 2) * scale);
    var h = Math.max(120, (maxY - minY + pad * 2) * scale);
    function sx(x) { return ((x - minX + pad) * scale).toFixed(1); }
    function sy(y) { return ((maxY - y + pad) * scale).toFixed(1); }

    var svg = [];
    svg.push('<svg class="tikz-svg" viewBox="0 0 ' + w.toFixed(0) + " " + h.toFixed(0) + '" width="' + Math.min(w, 520).toFixed(0) + '">');
    svg.push('<defs><marker id="v-arrow" markerWidth="8" markerHeight="8" refX="7" refY="3.5" orient="auto"><path d="M0,0 L8,3.5 L0,7 Z" fill="currentColor"/></marker></defs>');

    primitives.forEach(function (p) {
      var st = p.style || {};
      var dashAttr = st.dash ? ' stroke-dasharray="' + st.dash + '"' : "";
      if (p.type === "grid") {
        for (var gx = Math.ceil(Math.min(p.p1.x, p.p2.x)); gx <= Math.floor(Math.max(p.p1.x, p.p2.x)); gx++) {
          svg.push('<line x1="' + sx(gx) + '" y1="' + sy(p.p1.y) + '" x2="' + sx(gx) + '" y2="' + sy(p.p2.y) + '" stroke="var(--rule)" stroke-width="0.7"/>');
        }
        for (var gy = Math.ceil(Math.min(p.p1.y, p.p2.y)); gy <= Math.floor(Math.max(p.p1.y, p.p2.y)); gy++) {
          svg.push('<line x1="' + sx(p.p1.x) + '" y1="' + sy(gy) + '" x2="' + sx(p.p2.x) + '" y2="' + sy(gy) + '" stroke="var(--rule)" stroke-width="0.7"/>');
        }
      } else if (p.type === "circle") {
        svg.push('<circle cx="' + sx(p.c.x) + '" cy="' + sy(p.c.y) + '" r="' + (p.r * scale).toFixed(1) + '" stroke="' + st.stroke + '" fill="' + st.fill + '" stroke-width="' + st.width + '"' + dashAttr + "/>");
      } else if (p.type === "rect") {
        var rx = Math.min(parseFloat(sx(p.p1.x)), parseFloat(sx(p.p2.x)));
        var ry = Math.min(parseFloat(sy(p.p1.y)), parseFloat(sy(p.p2.y)));
        var rw = Math.abs(parseFloat(sx(p.p2.x)) - parseFloat(sx(p.p1.x)));
        var rh = Math.abs(parseFloat(sy(p.p2.y)) - parseFloat(sy(p.p1.y)));
        svg.push('<rect x="' + rx.toFixed(1) + '" y="' + ry.toFixed(1) + '" width="' + rw.toFixed(1) + '" height="' + rh.toFixed(1) + '" stroke="' + st.stroke + '" fill="' + st.fill + '" stroke-width="' + st.width + '"' + dashAttr + "/>");
      } else if (p.type === "poly") {
        var d = p.pts.map(function (pt, idx) { return (idx === 0 ? "M" : "L") + sx(pt.x) + "," + sy(pt.y); }).join(" ") + (p.cycle ? " Z" : "");
        var mk = st.arrowEnd ? ' marker-end="url(#v-arrow)"' : "";
        svg.push('<path d="' + d + '" stroke="' + st.stroke + '" fill="' + (p.cycle ? st.fill : "none") + '" stroke-width="' + st.width + '"' + dashAttr + mk + "/>");
      } else if (p.type === "node") {
        var txt = p.label.replace(/^\$|\$$/g, "");
        var isDraw = /draw/.test(p.opt);
        if (isDraw) {
          svg.push('<circle cx="' + sx(p.pt.x) + '" cy="' + sy(p.pt.y) + '" r="15" stroke="currentColor" fill="var(--paper-bg)" stroke-width="1.3"/>');
        }
        var dy = /above/.test(p.opt) ? -12 : (/below/.test(p.opt) ? 16 : 4);
        var dx = /right/.test(p.opt) ? 14 : (/left/.test(p.opt) ? -14 : 0);
        svg.push('<text x="' + (parseFloat(sx(p.pt.x)) + dx).toFixed(1) + '" y="' + (parseFloat(sy(p.pt.y)) + dy).toFixed(1) + '" text-anchor="middle" font-size="13" fill="currentColor" font-family="KaTeX_Main, serif">' + escapeHtml(txt) + "</text>");
      }
    });

    svg.push("</svg>");
    return '<div class="tikz-wrap">' + svg.join("") + "</div>";
  }

  function VellumCompiler() {}

  VellumCompiler.prototype.compile = function (source, opts) {
    opts = opts || {};
    var bibEntries = parseBibtex(opts.bibContent || "");
    var projectFiles = opts.projectFiles || {};
    var projectBaseUrl = opts.projectBaseUrl || "";
    var bibStyle = opts.bibStyle || "ieee";

    // Inline \input{} and \include{}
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

    // Pass 1: Pre-scan headings, numbered equations, figures, tables, theorems & labels
    var scanCounters = [0, 0, 0, 0];
    var scanEq = 0, scanFig = 0, scanTab = 0, scanThm = 0;
    var lastAnchorNum = "";

    var scanRe = /\\(chapter|section|subsection|subsubsection)(\*?)\{([^}]+)\}|\\begin\{(equation|align|gather|figure|table|theorem|lemma|proposition|corollary|definition)\}|\\label\{([^}]+)\}/g;
    var sm;
    while ((sm = scanRe.exec(body)) !== null) {
      if (sm[1]) {
        var star = sm[2] === "*";
        var hType = sm[1];
        if (!star) {
          if (hType === "chapter") { scanCounters[0]++; scanCounters[1] = 0; scanCounters[2] = 0; scanCounters[3] = 0; lastAnchorNum = "" + scanCounters[0]; }
          else if (hType === "section") { scanCounters[1]++; scanCounters[2] = 0; scanCounters[3] = 0; lastAnchorNum = scanCounters[0] > 0 ? scanCounters[0] + "." + scanCounters[1] : "" + scanCounters[1]; }
          else if (hType === "subsection") { scanCounters[2]++; scanCounters[3] = 0; lastAnchorNum = (scanCounters[0] > 0 ? scanCounters[0] + "." : "") + scanCounters[1] + "." + scanCounters[2]; }
          else if (hType === "subsubsection") { scanCounters[3]++; lastAnchorNum = (scanCounters[0] > 0 ? scanCounters[0] + "." : "") + scanCounters[1] + "." + scanCounters[2] + "." + scanCounters[3]; }
        }
      } else if (sm[4]) {
        var env = sm[4];
        if (env === "equation" || env === "align" || env === "gather") { scanEq++; lastAnchorNum = "" + scanEq; }
        else if (env === "figure") { scanFig++; lastAnchorNum = "" + scanFig; }
        else if (env === "table") { scanTab++; lastAnchorNum = "" + scanTab; }
        else { scanThm++; lastAnchorNum = "" + scanThm; }
      } else if (sm[5]) {
        state.labels[sm[5].trim()] = lastAnchorNum || "1";
      }
    }

    function registerCite(key) {
      key = key.trim();
      if (!state.citedMap[key]) {
        state.citedOrder.push(key);
        var entry = state.bibEntries[key];
        var num = state.citedOrder.length;
        if (state.bibStyle === "apa" && entry) {
          var authorLast = (entry.author || key).split(",")[0].split(" ").pop();
          state.citedMap[key] = authorLast + ", " + (entry.year || "n.d.");
        } else if (state.bibStyle === "alpha" && entry) {
          var initials = (entry.author || key).slice(0, 3);
          var yr = (entry.year || "00").slice(-2);
          state.citedMap[key] = initials + yr;
        } else {
          state.citedMap[key] = "" + num;
        }
      }
      return state.citedMap[key];
    }

    function renderInline(text) {
      if (!text) return "";
      var out = "";
      var i = 0;
      var len = text.length;

      while (i < len) {
        // Inline display math \[...\]
        if (text[i] === "\\" && text[i + 1] === "[") {
          var endBracket = text.indexOf("\\]", i + 2);
          if (endBracket !== -1) {
            var dmContent = text.slice(i + 2, endBracket);
            out += '<div class="math-display-wrap" data-latex="' + escapeHtml(dmContent) + '"><div class="math-display-inner">' + renderKatex(dmContent, true, state.meta.macros) + "</div></div>";
            i = endBracket + 2;
            continue;
          }
        }
        // Inline math \(...\)
        if (text[i] === "\\" && text[i + 1] === "(") {
          var endParen = text.indexOf("\\)", i + 2);
          if (endParen !== -1) {
            var imContent = text.slice(i + 2, endParen);
            out += '<span class="math-inline" data-latex="' + escapeHtml(imContent) + '">' + renderKatex(imContent, false, state.meta.macros) + "</span>";
            i = endParen + 2;
            continue;
          }
        }
        // $$...$$
        if (text[i] === "$" && text[i + 1] === "$") {
          var endDD = text.indexOf("$$", i + 2);
          if (endDD !== -1) {
            var ddContent = text.slice(i + 2, endDD);
            out += '<div class="math-display-wrap" data-latex="' + escapeHtml(ddContent) + '"><div class="math-display-inner">' + renderKatex(ddContent, true, state.meta.macros) + "</div></div>";
            i = endDD + 2;
            continue;
          }
        }
        // $...$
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
        // Escaped punctuation / line break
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
          if ("$%&_#{}".indexOf(escChar) !== -1) {
            out += escapeHtml(escChar);
            i += 2;
            continue;
          }
          if (escChar === " " || escChar === "," || escChar === ";") {
            out += "&nbsp;";
            i += 2;
            continue;
          }
          // Command name
          var cmdMatch = text.slice(i + 1).match(/^([a-zA-Z]+\*?)/);
          if (cmdMatch) {
            var cmd = cmdMatch[1];
            var nextPos = i + 1 + cmd.length;
            while (nextPos < len && text[nextPos] === " ") nextPos++;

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
              var c2 = c1 ? extractBalanced(text, c1.end, "{", "}") : null;
              if (c1 && c2) { out += '<span style="color:' + escapeHtml(c1.content) + '">' + renderInline(c2.content) + "</span>"; i = c2.end; continue; }
            }
            if (cmd === "href") {
              var u1 = extractBalanced(text, nextPos, "{", "}");
              var u2 = u1 ? extractBalanced(text, u1.end, "{", "}") : null;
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
                if (ob) { optNote = ob.content; nextPos = ob.end; }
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
              var imgStyle = "max-width:90%";
              if (text[nextPos] === "[") {
                var ib = extractBalanced(text, nextPos, "[", "]");
                if (ib) {
                  var wm = ib.content.match(/width\s*=\s*([\d.]+)\\(?:linewidth|textwidth)/);
                  if (wm) imgStyle = "width:" + Math.round(parseFloat(wm[1]) * 100) + "%";
                  nextPos = ib.end;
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
            // Fallback: skip unknown command cleanly without crashing prose
            i = nextPos;
            continue;
          }
        }

        // Stack Exchange / Markdown-friendly prose ergonomics when in Zero-Boilerplate Mode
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

        // Typographic punctuation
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
      var colIdx = 0;
      for (var k = 0; k < spec.length; k++) {
        var ch = spec[k];
        if (ch === "|") {
          if (colAligns.length === 0) vLeft[0] = true;
          else vRight[colAligns.length - 1] = true;
        } else if (ch === "l" || ch === "c" || ch === "r" || ch === "p") {
          colAligns.push(ch === "c" ? "center" : (ch === "r" ? "right" : "left"));
          if (ch === "p" && spec[k + 1] === "{") {
            var pb = extractBalanced(spec, k + 1, "{", "}");
            if (pb) k = pb.end - 1;
          }
          colIdx++;
        }
      }

      var rawRows = content.split(/\\\\(?:\[[^\]]*\])?/);
      var html = ['<div class="tex-table-wrap"><table class="tex-table">'];
      var pendingRule = "";

      for (var r = 0; r < rawRows.length; r++) {
        var row = rawRows[r].trim();
        if (!row) continue;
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

        var cells = row.split(/(?<!\\)&/);
        var rowHtml = '<tr class="' + pendingRule + '">';
        pendingRule = "";
        var curCol = 0;
        for (var c = 0; c < cells.length; c++) {
          var cell = cells[c].trim();
          var colspan = 1;
          var align = colAligns[curCol] || "left";
          var mc = cell.match(/^\\multicolumn\{(\d+)\}\{([^}]+)\}\{([\s\S]*)\}$/);
          if (mc) {
            colspan = parseInt(mc[1], 10) || 1;
            if (mc[2].indexOf("c") !== -1) align = "center";
            else if (mc[2].indexOf("r") !== -1) align = "right";
            cell = mc[3];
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

    function renderBlocks(text, lineOffset) {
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

          // Markdown headings in zero-boilerplate mode
          if (!hasDocEnv && /^#{1,3}\s+/.test(para)) {
            var hm = para.match(/^(#{1,3})\s+([\s\S]+)$/);
            var lvl = hm[1].length;
            var tag = lvl === 1 ? "h2" : (lvl === 2 ? "h3" : "h4");
            var cls = lvl === 1 ? "tex-section" : (lvl === 2 ? "tex-subsection" : "tex-subsubsection");
            emitBlock("<" + tag + ' class="' + cls + '">' + renderInline(hm[2]) + "</" + tag + ">", cursor);
            cursor += paras[p].length + 2;
            continue;
          }

          // Markdown bullet list in zero-boilerplate mode
          if (!hasDocEnv && /^[-*]\s+/.test(para)) {
            var items = para.split(/\n/).filter(function (l) { return /^[-*]\s+/.test(l.trim()); });
            var liHtml = items.map(function (it) { return "<li>" + renderInline(it.trim().replace(/^[-*]\s+/, "")) + "</li>"; }).join("");
            emitBlock('<ul class="tex-list">' + liHtml + "</ul>", cursor);
            cursor += paras[p].length + 2;
            continue;
          }

          emitBlock('<p class="tex-para">' + renderInline(para.replace(/\n/g, " ")) + "</p>", cursor);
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
          // Find matching nested \end{envName}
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

          // Math display environments
          if (/^(equation|align|alignat|gather|multline|flalign|split)\*?$/.test(envName)) {
            var numbered = envName.slice(-1) !== "*";
            var labelHtml = "";
            var cleanMath = innerBody.replace(/\\label\{([^}]+)\}/g, function (_, l) {
              labelHtml = '<span id="lbl-' + escapeHtml(l.trim()) + '"></span>';
              return "";
            });
            var katexInput = envName.replace(/\*$/, "") === "equation"
              ? cleanMath
              : "\\begin{" + envName.replace(/\*$/, "") + "*}\n" + cleanMath + "\n\\end{" + envName.replace(/\*$/, "") + "*}";
            var tagHtml = "";
            if (numbered) {
              state.eqCounter++;
              tagHtml = '<span class="eq-tag">(' + state.eqCounter + ")</span>";
            }
            emitBlock(
              labelHtml + '<div class="math-display-wrap" data-latex="' + escapeHtml(katexInput) + '"><div class="math-display-inner">' +
              renderKatex(katexInput, true, state.meta.macros) + "</div>" + tagHtml + "</div>",
              startIdx
            );
          } else if (envName === "abstract") {
            emitBlock('<div class="doc-abstract"><div class="doc-abstract-title">Abstract</div>' + renderBlocks(innerBody.trim(), lineAt(innerStart)) + "</div>", startIdx);
          } else if (envName === "itemize" || envName === "enumerate") {
            var tagL = envName === "itemize" ? "ul" : "ol";
            var parts = innerBody.split(/\\item(?:\[[^\]]*\])?/).slice(1);
            var lis = parts.map(function (it) { return "<li>" + renderInline(it.trim()) + "</li>"; }).join("");
            emitBlock("<" + tagL + ' class="tex-list">' + lis + "</" + tagL + ">", startIdx);
          } else if (envName === "description") {
            var dParts = innerBody.split(/\\item/).slice(1);
            var dRows = dParts.map(function (it) {
              var trimmed = it.trim();
              if (trimmed[0] === "[") {
                var b = extractBalanced(trimmed, 0, "[", "]");
                if (b) return '<div class="desc-row"><dt>' + renderInline(b.content) + "</dt><dd>" + renderInline(trimmed.slice(b.end).trim()) + "</dd></div>";
              }
              return '<div class="desc-row"><dd>' + renderInline(trimmed) + "</dd></div>";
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
            var fBody = innerBody.replace(/^\[[^\]]*\]/, "");
            var capText = "";
            var lblHtml = "";
            fBody = fBody.replace(/\\label\{([^}]+)\}/g, function (_, l) {
              lblHtml = '<span id="lbl-' + escapeHtml(l.trim()) + '"></span>';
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
            emitBlock(lblHtml + '<figure class="tex-figure">' + renderBlocks(fBody.trim(), lineAt(innerStart)) + capHtml + "</figure>", startIdx);
          } else if (envName === "proof") {
            var pTitle = "Proof";
            var pBody = innerBody.trim();
            if (pBody[0] === "[") {
              var pb = extractBalanced(pBody, 0, "[", "]");
              if (pb) { pTitle = pb.content; pBody = pBody.slice(pb.end).trim(); }
            }
            emitBlock('<div class="tex-proof"><span class="proof-head">' + renderInline(pTitle) + '.</span> ' + renderInline(pBody) + '<span class="qed-box">&#9633;</span></div>', startIdx);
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
              thmLbl = '<span id="lbl-' + escapeHtml(l.trim()) + '"></span>';
              return "";
            });
            emitBlock(
              thmLbl + '<div class="tex-theorem ' + (thmDef.italic ? "style-italic" : "") + '"><span class="thm-head">' +
              escapeHtml(thmDef.title) + " " + state.thmCounter + thmOpt + '.</span><span class="thm-body">' + renderInline(thmBody) + "</span></div>",
              startIdx
            );
          } else if (envName === "quote" || envName === "quotation") {
            emitBlock('<blockquote class="tex-quote">' + renderInline(innerBody.trim()) + "</blockquote>", startIdx);
          } else if (envName === "center") {
            emitBlock('<div class="tex-center">' + renderBlocks(innerBody.trim(), lineAt(innerStart)) + "</div>", startIdx);
          } else if (envName === "verbatim" || envName === "lstlisting") {
            var codeText = innerBody.replace(/^\[[^\]]*\]/, "").replace(/^\n/, "").replace(/\n$/, "");
            emitBlock('<pre class="tex-code">' + (envName === "lstlisting" ? highlightCode(codeText) : escapeHtml(codeText)) + "</pre>", startIdx);
          } else if (envName === "tikzpicture") {
            var tBody2 = innerBody.replace(/^\[[^\]]*\]/, "");
            emitBlock(compileTikzToSvg(tBody2, state.meta.macros), startIdx);
          } else if (envName === "frame") {
            var frBody = innerBody.trim();
            var frTitle = "";
            var ftm = frBody.match(/\\frametitle\{([^}]+)\}/);
            if (ftm) {
              frTitle = ftm[1];
              frBody = frBody.replace(ftm[0], "");
            } else if (frBody[0] === "{") {
              var fb2 = extractBalanced(frBody, 0, "{", "}");
              if (fb2) { frTitle = fb2.content; frBody = frBody.slice(fb2.end); }
            }
            emitBlock(
              '<div class="vellum-slide">' + (frTitle ? '<div class="slide-title">' + renderInline(frTitle) + "</div>" : "") +
              renderBlocks(frBody.trim(), lineAt(innerStart)) + "</div>",
              startIdx
            );
          } else {
            emitBlock(renderBlocks(innerBody.trim(), lineAt(innerStart)), startIdx);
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

    var renderedBody = renderBlocks(body, bodyStartLine);

    // Build TOC if requested
    if (renderedBody.indexOf("<!--TOC_PLACEHOLDER-->") !== -1) {
      var tocHtml = '<div class="doc-toc"><div class="doc-toc-title">Contents</div>' +
        state.toc.map(function (t) {
          return '<div class="doc-toc-item lvl-' + t.level + '"><span>' + escapeHtml(t.num) + " &nbsp; " + renderInline(t.title) + "</span></div>";
        }).join("") + "</div>";
      renderedBody = renderedBody.replace("<!--TOC_PLACEHOLDER-->", tocHtml);
    }

    // Footnotes
    if (state.footnotes.length > 0) {
      renderedBody += '<div class="doc-footnotes">' +
        state.footnotes.map(function (fn, idx) {
          return '<div class="fn-row"><sup>' + (idx + 1) + "</sup> " + fn + "</div>";
        }).join("") + "</div>";
    }

    // Bibliography
    if (state.citedOrder.length > 0) {
      var bibHtml = '<div id="bib-section" class="doc-bibliography"><div class="doc-bib-title">References</div>';
      state.citedOrder.forEach(function (key) {
        var entry = state.bibEntries[key];
        var label = state.bibStyle === "apa" ? "" : "[" + state.citedMap[key] + "]";
        var text = entry
          ? escapeHtml(entry.author || "Unknown Author") + ". " +
            "<em>" + escapeHtml(entry.title || key) + "</em>. " +
            (entry.journal ? escapeHtml(entry.journal) + ", " : (entry.booktitle ? "In " + escapeHtml(entry.booktitle) + ", " : "")) +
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
