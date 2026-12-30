// v2026.12.30
// What the reader does inside a chapter: its look, its pages when they are turned, the words in it by number, for
// reading aloud, highlights and search, and what a finger does to them.
(function () {
    if (window.Kue) return;

    // How a chapter is laid out: scrolled, cut into pages, or a page drawn whole by the book itself.
    var SCROLLED = 0;
    var TURNED = 1;
    var DRAWN = 2;

    var BLOCKS = 'p,h1,h2,h3,h4,h5,h6,li,blockquote,pre,dd,dt,figcaption,caption,td,th,div,section,article,aside,body';
    var NOT_READ = 'script,style,title,rt,rp,.kue-over';
    var root = document.documentElement;
    var way = SCROLLED;
    var page = 0;
    var pages = 1;
    // 1 when a chapter's pages run on to the right, -1 when to the left.
    var side = 1;
    var lines = null;
    var lineOf = null;
    var lights = [];
    var bold = false;
    // The first letter that shows, noted while the page is at rest. A new size of screen moves the words at once, so by
    // then it is too late to see which they were.
    var anchor = null;
    var noting = 0;

    function rested() {
        anchor = null;
        clearTimeout(noting);
        noting = setTimeout(function () {
            if (way !== DRAWN) anchor = first();
        }, 60);
    }

    // The size of the screen the chapter is seen through. The window's own is of no use: where words run on beside the
    // screen, as pages do, a phone gives the width of them all.
    var glass = null;

    function measure() {
        if (!glass) {
            glass = document.createElement('div');
            glass.style.cssText =
                'position:fixed!important;left:0!important;top:0!important;width:100vw!important;height:100vh!important;' +
                'max-width:none!important;margin:0!important;visibility:hidden!important;pointer-events:none!important';
            root.appendChild(glass);
        }
        return glass.getBoundingClientRect();
    }

    function wide() {
        return measure().width;
    }

    function tall() {
        return measure().height;
    }

    function style(id, css) {
        var s = document.getElementById(id);
        if (!s) {
            s = document.createElement('style');
            s.id = id;
            (document.head || root).appendChild(s);
        }
        if (s.textContent !== css) s.textContent = css;
    }

    // The words of the chapter

    // The chapter's words as lines, one for each block or stretch of words between blocks. In [text] any run of spaces
    // is one space; [nodes] and [offs] say which node of the page each letter is in, and where in it.
    function read() {
        if (lines) return lines;
        lines = [];
        lineOf = new Map();
        var line = null;
        var block = null;
        var gap = false;
        var walk = document.createTreeWalker(document.body, NodeFilter.SHOW_TEXT | NodeFilter.SHOW_ELEMENT);
        for (var n = walk.nextNode(); n; n = walk.nextNode()) {
            if (n.nodeType === 1) {
                if (/^br$/i.test(n.tagName)) gap = true;
                continue;
            }
            var el = n.parentElement;
            if (!el || el.closest(NOT_READ)) continue;
            var b = el.closest(BLOCKS) || document.body;
            if (b !== block) {
                block = b;
                line = null;
                gap = false;
            }
            var data = n.data;
            if (!line) {
                if (!/\S/.test(data)) continue;
                line = { text: '', nodes: [], offs: [] };
                lines.push(line);
            }
            lineOf.set(n, lines.length - 1);
            var out = '';
            for (var i = 0; i < data.length; i++) {
                if (/\s/.test(data[i])) {
                    gap = true;
                    continue;
                }
                if (gap && line.nodes.length) {
                    out += ' ';
                    // The space belongs to the letter before it.
                    line.nodes.push(line.nodes[line.nodes.length - 1]);
                    line.offs.push(line.offs[line.offs.length - 1]);
                }
                gap = false;
                out += data[i];
                line.nodes.push(n);
                line.offs.push(i);
            }
            line.text += out;
        }
        return lines;
    }

    // The words from letter [a] of line [i] up to letter [b] of line [j].
    function range(i, a, j, b) {
        var all = read();
        var from = all[i];
        var to = all[j];
        if (!from || !to || !from.nodes.length || !to.nodes.length) return null;
        a = Math.max(0, Math.min(from.nodes.length - 1, a));
        b = Math.max(0, Math.min(to.nodes.length - 1, b - 1));
        var r = document.createRange();
        r.setStart(from.nodes[a], from.offs[a]);
        r.setEnd(to.nodes[b], to.offs[b] + 1);
        return r;
    }

    function boxes(r) {
        return r ? Array.prototype.filter.call(r.getClientRects(), function (x) {
            return x.width > 0.5 && x.height > 0.5;
        }) : [];
    }

    // The page that a spot on the screen, [left] from its edge, is on.
    function pageAt(left) {
        return page + side * Math.floor((left + 1) / wide());
    }

    function boxAt(i, c) {
        var line = read()[i];
        for (var k = c; line && k < line.nodes.length; k++) {
            var r = boxes(range(i, k, i, k + 1));
            if (r.length) return r[0];
        }
        return null;
    }

    function pageOf(i, c) {
        var r = boxAt(i, c);
        return r ? pageAt(r.left) : -1;
    }

    // The first letter that shows on the page or, scrolled, on the screen.
    function first() {
        var all = read();
        function shows(i, c) {
            var r = boxAt(i, c);
            if (!r) return false;
            return way === TURNED ? pageAt(r.left) >= page : r.bottom > 4;
        }
        for (var i = 0; i < all.length; i++) {
            var last = all[i].nodes.length - 1;
            if (!shows(i, last)) continue;
            var lo = 0;
            var hi = last;
            while (lo < hi) {
                var mid = (lo + hi) >> 1;
                if (shows(i, mid)) hi = mid;
                else lo = mid + 1;
            }
            // From the start of a word.
            while (lo > 0 && lo < last && all[i].text[lo - 1] !== ' ') lo++;
            return { line: i, at: lo };
        }
        return { line: 0, at: 0 };
    }

    // The line and letter that spot [off] of [node] is; [end] when it closes a stretch of words.
    function spotOf(node, off, end) {
        read();
        var walk;
        if (node.nodeType !== 3) {
            var kids = node.childNodes;
            var at = end ? kids[off - 1] : kids[off];
            walk = document.createTreeWalker(document.body, NodeFilter.SHOW_TEXT);
            if (at && at.nodeType === 3) node = at;
            else {
                walk.currentNode = at || node;
                node = end && at ? lastWords(at) || walk.previousNode() : walk.nextNode();
            }
            off = end && node ? node.length : 0;
        }
        while (node && !lineOf.has(node)) {
            walk = walk || document.createTreeWalker(document.body, NodeFilter.SHOW_TEXT);
            walk.currentNode = node;
            node = end ? walk.previousNode() : walk.nextNode();
            off = end && node ? node.length : 0;
        }
        if (!node) return null;
        var i = lineOf.get(node);
        var line = lines[i];
        var found = -1;
        for (var c = 0; c < line.nodes.length; c++) {
            if (line.nodes[c] !== node) continue;
            if (end ? line.offs[c] < off : line.offs[c] >= off) {
                found = c;
                if (!end) break;
            }
        }
        if (found < 0) found = end ? 0 : line.nodes.length - 1;
        // A space has the place of the letter before it, and is not picked out with it.
        while (end && found > 0 && line.text[found] === ' ') found--;
        return { line: i, at: end ? found + 1 : found };
    }

    function lastWords(el) {
        var walk = document.createTreeWalker(el, NodeFilter.SHOW_TEXT);
        var last = null;
        for (var n = walk.nextNode(); n; n = walk.nextNode()) last = n;
        return last;
    }

    // The first letters of each word in heavier type, which leads the eye along the line.
    function embolden() {
        if (bold || way === DRAWN) return;
        bold = true;
        var walk = document.createTreeWalker(document.body, NodeFilter.SHOW_TEXT);
        var all = [];
        for (var n = walk.nextNode(); n; n = walk.nextNode()) {
            if (/\S/.test(n.data) && !n.parentElement.closest(NOT_READ + ',pre,code,h1,h2,h3,h4,h5,h6,svg')) all.push(n);
        }
        all.forEach(function (n) {
            var bits = document.createDocumentFragment();
            n.data.split(/([\p{L}\p{N}]+)/u).forEach(function (w, i) {
                if (!w) return;
                if (i % 2 === 0) {
                    bits.appendChild(document.createTextNode(w));
                    return;
                }
                var k = Math.ceil(w.length * (w.length > 3 ? 0.45 : 0.6));
                var b = document.createElement('b');
                b.className = 'kue-lead';
                b.textContent = w.slice(0, k);
                bits.appendChild(b);
                if (k < w.length) bits.appendChild(document.createTextNode(w.slice(k)));
            });
            n.parentNode.replaceChild(bits, n);
        });
        lines = null;
    }

    // What is laid over the words: highlights, the words being read aloud, a word found

    function sheet(name) {
        var id = 'kue-' + name;
        var s = document.getElementById(id);
        if (!s) {
            s = document.createElement('div');
            s.id = id;
            s.className = 'kue-over';
            document.body.appendChild(s);
        }
        return s;
    }

    // Lays a colour over [r] in the sheet [on]. A line of words is one box, however many pieces the words are in.
    function lay(on, r, colour, under) {
        var b = document.body.getBoundingClientRect();
        var by = way === DRAWN && document.body.offsetWidth ? b.width / document.body.offsetWidth : 1;
        var rows = [];
        boxes(r).forEach(function (x) {
            var l = rows[rows.length - 1];
            if (l && Math.abs((l.top + l.bottom) / 2 - (x.top + x.bottom) / 2) < Math.min(l.bottom - l.top, x.height) / 2 &&
                x.left < l.right + wide() / 3 && x.right > l.left) {
                l.left = Math.min(l.left, x.left);
                l.right = Math.max(l.right, x.right);
                l.top = Math.min(l.top, x.top);
                l.bottom = Math.max(l.bottom, x.bottom);
            } else rows.push({ left: x.left, right: x.right, top: x.top, bottom: x.bottom });
        });
        rows.forEach(function (x) {
            var d = document.createElement('div');
            d.style.cssText =
                'left:' + (x.left - b.left) / by + 'px;top:' + ((under ? x.bottom - 2 : x.top - 1) - b.top) / by + 'px;width:' +
                (x.right - x.left) / by + 'px;height:' + (under ? 3 : x.bottom - x.top + 2) / by + 'px;background:' + colour +
                ' !important';
            on.appendChild(d);
        });
        return rows;
    }

    function drawLights() {
        var s = sheet('lights');
        s.textContent = '';
        lights.forEach(function (x) {
            var r = range(x.line, x.at, x.lineTo, x.atTo);
            lay(s, r, x.colour, x.under);
            // A note has a mark after its last word.
            if (x.note) {
                var last = boxes(r).pop();
                var b = document.body.getBoundingClientRect();
                if (!last) return;
                var d = document.createElement('div');
                d.style.cssText =
                    'left:' + (last.right - b.left - 1) + 'px;top:' + (last.top - b.top - 4) +
                    'px;width:9px;height:9px;border-radius:5px;background:' + x.strong + ' !important';
                s.appendChild(d);
            }
        });
    }

    function lightAt(x, y) {
        for (var k = lights.length - 1; k >= 0; k--) {
            var l = lights[k];
            var hit = boxes(range(l.line, l.at, l.lineTo, l.atTo)).some(function (r) {
                return x >= r.left - 4 && x <= r.right + 4 && y >= r.top - 4 && y <= r.bottom + 4;
            });
            if (hit) return l.id;
        }
        return '';
    }

    // Getting about

    function go(to) {
        page = Math.max(0, Math.min(pages - 1, to));
        document.body.style.setProperty('transform', 'translateX(' + -side * page * wide() + 'px)', 'important');
        rested();
        return page;
    }

    // The page that the last words or picture of the chapter end on.
    function lastPage() {
        var last = 0;
        var all = read();
        for (var i = all.length - 1; i >= 0; i--) {
            var r = boxes(range(i, all[i].nodes.length - 1, i, all[i].nodes.length));
            if (!r.length) continue;
            last = pageAt(r[r.length - 1].left);
            break;
        }
        document.querySelectorAll('img,svg,video,hr,table').forEach(function (el) {
            var r = el.getClientRects();
            if (r.length && r[r.length - 1].width > 1) last = Math.max(last, pageAt(r[r.length - 1].left));
        });
        return last;
    }

    // A page drawn whole is made as large as fits, in the middle.
    function fit() {
        var m = document.querySelector('meta[name=viewport]');
        var said = (m && m.getAttribute('content')) || '';
        var w = parseFloat((/width\s*=\s*([\d.]+)/.exec(said) || [])[1]);
        var h = parseFloat((/height\s*=\s*([\d.]+)/.exec(said) || [])[1]);
        var b = document.body;
        if (!w || !h) {
            w = Math.max(b.scrollWidth, 1);
            h = Math.max(b.scrollHeight, 1);
        }
        var by = Math.min(wide() / w, tall() / h);
        b.style.cssText +=
            ';margin:0!important;position:absolute!important;left:0!important;top:0!important;' +
            'transform-origin:0 0!important;width:' + w + 'px!important;height:' + h + 'px!important;transform:translate(' +
            (wide() - w * by) / 2 + 'px,' + (tall() - h * by) / 2 + 'px) scale(' + by + ')!important';
    }

    function room() {
        return Math.max(1, root.scrollHeight - tall());
    }

    // Brings the letter [c] of line [i] into sight; [calm] leaves the screen alone when it is well in sight already.
    function show(i, c, calm) {
        if (way === DRAWN) return;
        if (way === TURNED) {
            go(Math.max(0, pageOf(i, c)));
            return;
        }
        var r = boxAt(i, c);
        if (!r || (calm && r.top > tall() * 0.15 && r.bottom < tall() * 0.7)) return;
        window.scrollTo({ top: window.scrollY + r.top - tall() * 0.3, behavior: calm ? 'smooth' : 'auto' });
    }

    // Where in the chapter: how far through it, 0 to 1; the name of a spot in it; a line and letter; or null for where
    // it is now.
    function to(at, kept) {
        if (typeof at === 'string') {
            var el = document.getElementById(at) || document.getElementsByName(at)[0];
            if (way !== TURNED) {
                if (el) el.scrollIntoView();
            } else {
                var r = el && (el.getClientRects()[0] || el.getBoundingClientRect());
                go(r ? pageAt(r.left) : 0);
            }
        } else if (at && typeof at === 'object') show(at.line, at.at);
        else if (way === TURNED) {
            if (at === null && kept) show(kept.line, kept.at);
            else go(Math.round((at || 0) * (pages - 1)));
        } else if (at !== null) window.scrollTo(0, at * room());
        else if (kept) show(kept.line, kept.at);
    }

    // The words picked out by a finger

    function chosen() {
        var s = window.getSelection();
        if (!s || !s.rangeCount || s.isCollapsed || !s.toString().trim()) return null;
        var r = s.getRangeAt(0);
        var a = spotOf(r.startContainer, r.startOffset, false);
        var b = spotOf(r.endContainer, r.endOffset, true);
        if (!a || !b || b.line < a.line || (b.line === a.line && b.at <= a.at)) return null;
        var x = r.getBoundingClientRect();
        return {
            line: a.line,
            at: a.at,
            lineTo: b.line,
            atTo: b.at,
            text: words(a, b),
            top: x.top / tall(),
            bottom: x.bottom / tall(),
        };
    }

    // The word at a spot on the screen or close to it.
    function wordNear(x, y) {
        var c = document.caretRangeFromPoint(x, y);
        var a = c && c.startContainer.nodeType === 3 && spotOf(c.startContainer, c.startOffset, false);
        if (!a) return null;
        var t = read()[a.line].text;
        var i = a.at;
        var j = a.at;
        while (i > 0 && t[i - 1] !== ' ') i--;
        while (j < t.length && t[j] !== ' ') j++;
        var r = range(a.line, i, a.line, j);
        var near = boxes(r).some(function (b) {
            return x > b.left - 24 && x < b.right + 24 && y > b.top - 24 && y < b.bottom + 24;
        });
        return near ? r : null;
    }

    function words(a, b) {
        var all = read();
        var out = [];
        for (var i = a.line; i <= b.line; i++)
            out.push(all[i].text.slice(i === a.line ? a.at : 0, i === b.line ? b.at : undefined));
        return out.join('\n').trim();
    }

    window.Kue = {
        // Lays the chapter out, and says so under [token] once its letters are in.
        show: function (token, css, how, at, leads) {
            var had = document.getElementById('kue-style');
            var kept = at === null && had && way !== DRAWN ? anchor || first() : null;
            var laid = false;
            way = how;
            style('kue-style', css);
            if (leads) embolden();
            document.body.offsetWidth;
            function done() {
                if (laid) return;
                laid = true;
                window.scrollTo(0, way === SCROLLED ? window.scrollY : 0);
                pages = 1;
                page = Math.min(page, 0);
                var looks = window.getComputedStyle(document.body);
                side = looks.direction === 'rtl' ? -1 : 1;
                sheet('say').textContent = '';
                sheet('found').textContent = '';
                sheet('lights').textContent = '';
                if (way === TURNED) {
                    go(0);
                    pages = lastPage() + 1;
                } else if (way === DRAWN) fit();
                else document.body.style.removeProperty('transform');
                drawLights();
                to(at, kept);
                // The words asked for are the ones to stay with, wherever on their page they are.
                if (way !== DRAWN) rested();
                KueBook.laid(token, page, pages, looks.writingMode.indexOf('vertical') === 0);
            }
            if (document.fonts && document.fonts.status !== 'loaded') {
                document.fonts.ready.then(done);
                setTimeout(done, 1200);
            } else done();
        },
        go: function (n) {
            var s = window.getSelection();
            if (s) s.removeAllRanges();
            sheet('found').textContent = '';
            return go(n);
        },
        texts: function () {
            // Words the book hides are kept as empty lines, so the numbers of the others hold.
            return read().map(function (l) {
                return l.nodes[0].parentElement.getClientRects().length ? l.text : '';
            });
        },
        first: first,
        lights: function (all) {
            lights = all;
            drawLights();
        },
        // Lights the sentence from letter [a] to [b] of line [i], and in it the word from [c] to [d] being said; answers
        // the page that word is on.
        say: function (i, a, b, c, d, soft, strong) {
            var s = sheet('say');
            s.textContent = '';
            lay(s, range(i, a, i, b), soft);
            if (d > c) lay(s, range(i, c, i, d), strong);
            if (way === SCROLLED) show(i, d > c ? c : a, true);
            return way === TURNED ? pageOf(i, d > c ? c : a) : 0;
        },
        hush: function () {
            sheet('say').textContent = '';
        },
        // Goes to the [n]th place that [what] is in the chapter, and lights it.
        find: function (what, n, colour) {
            var all = read();
            what = what.toLowerCase();
            for (var i = 0; i < all.length; i++) {
                var t = all[i].text.toLowerCase();
                for (var c = t.indexOf(what); c >= 0; c = t.indexOf(what, c + what.length)) {
                    if (n-- > 0) continue;
                    show(i, c);
                    var s = sheet('found');
                    s.textContent = '';
                    lay(s, range(i, c, i, c + what.length), colour);
                    return page;
                }
            }
            return page;
        },
        // Scrolls a screen on (1) or back (-1); true when there is no more that way.
        roll: function (by) {
            var before = window.scrollY;
            if (by > 0 ? before >= room() - 2 : before <= 2) return true;
            window.scrollTo({ top: before + by * tall() * 0.88, behavior: 'smooth' });
            return false;
        },
        drop: function () {
            var s = window.getSelection();
            if (s) s.removeAllRanges();
        },
    };

    var picking = 0;
    document.addEventListener('selectionchange', function () {
        clearTimeout(picking);
        picking = setTimeout(function () {
            KueBook.chose(JSON.stringify(chosen()));
        }, 120);
    });

    // The address of a picture that was touched; empty for anything else, and for a small one within a line of words.
    function pictureIn(i) {
        if (way === DRAWN || !i.getBoundingClientRect || i.getBoundingClientRect().height < 60) return '';
        if (i.tagName === 'image' && i.href) return new URL(i.href.baseVal, document.baseURI).href;
        return i.tagName === 'IMG' && i.naturalWidth > 120 ? i.currentSrc || i.src : '';
    }

    // A finger held on a picture opens it large. Held between words it picks out the word nearest to it, where the phone
    // by itself would pick none.
    var held = 0;
    var from = null;
    var opened = false;
    document.addEventListener(
        'touchstart',
        function (e) {
            clearTimeout(held);
            if (e.touches.length !== 1) return;
            from = e.touches[0];
            opened = false;
            var picture = pictureIn(e.target);
            held = setTimeout(function () {
                if (picture) {
                    opened = true;
                    KueBook.picture(picture);
                    return;
                }
                var s = window.getSelection();
                if (!s || !s.isCollapsed) return;
                var w = wordNear(from.clientX, from.clientY);
                if (!w) return;
                s.removeAllRanges();
                s.addRange(w);
            }, picture ? 420 : 750);
        },
        { passive: true }
    );
    document.addEventListener(
        'touchmove',
        function (e) {
            var t = e.touches[0];
            if (from && Math.abs(t.clientX - from.clientX) + Math.abs(t.clientY - from.clientY) > 12) clearTimeout(held);
        },
        { passive: true }
    );
    // A picture that was opened isn't picked out as well.
    document.addEventListener('contextmenu', function (e) {
        if (opened) e.preventDefault();
    });
    ['touchend', 'touchcancel'].forEach(function (n) {
        document.addEventListener(n, function () {
            clearTimeout(held);
        });
    });

    document.addEventListener('click', function (e) {
        var s = window.getSelection();
        if (s && !s.isCollapsed) return;
        var a = e.target.closest && e.target.closest('a[href]');
        if (a) {
            var kind = (a.getAttribute('epub:type') || '') + ' ' + (a.getAttribute('role') || '') + ' ' + a.className;
            var small = a.querySelector('sup') || a.closest('sup') || /^\W*(\d{1,4}|[a-z*†‡])\W*$/i.test(a.textContent);
            if (a.href.indexOf('#') > 0 && (/noteref/.test(kind) || (small && /note|sup|ref/i.test(kind + a.innerHTML)) || small)) {
                e.preventDefault();
                KueBook.note(a.href);
            }
            return;
        }
        KueBook.tapped(e.clientX / wide(), e.clientY / tall(), lightAt(e.clientX, e.clientY));
    });

    var rest = 0;
    window.addEventListener('scroll', function () {
        if (way === TURNED) {
            // Something in the page was brought into view: the page it is on is shown.
            var by = side * Math.round(window.scrollX / wide());
            if (window.scrollX || window.scrollY) window.scrollTo(0, 0);
            if (by) KueBook.moved(go(page + by));
            return;
        }
        if (way !== SCROLLED) return;
        clearTimeout(rest);
        rest = setTimeout(function () {
            rested();
            KueBook.at(window.scrollY / room());
        }, 250);
    });
})();
