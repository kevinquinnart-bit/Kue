// v2026.12.29
// What the reader does inside a chapter: its look, its pages when they are turned, and its lines for reading aloud.
(function () {
    if (window.Kue) return;

    // How a chapter is laid out: scrolled, cut into pages, or a page drawn whole by the book itself.
    var SCROLLED = 0;
    var TURNED = 1;
    var DRAWN = 2;

    var BLOCKS = 'p,h1,h2,h3,h4,h5,h6,li,blockquote,pre,dd,dt,figcaption,td,div';
    var root = document.documentElement;
    var way = SCROLLED;
    var page = 0;
    var pages = 1;
    // 1 when a chapter's pages run on to the right, -1 when to the left.
    var side = 1;
    var lines = null;

    function wide() {
        return root.getBoundingClientRect().width || window.innerWidth;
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

    // Every block with words of its own, in order.
    function blocks() {
        if (lines) return lines;
        lines = [];
        document.querySelectorAll(BLOCKS).forEach(function (el) {
            if (el.querySelector(BLOCKS) || !el.innerText || !el.innerText.trim()) return;
            lines.push(el);
        });
        return lines;
    }

    // The page that a spot on the screen, [left] from its edge, is on.
    function pageAt(left) {
        return page + side * Math.floor((left + 1) / wide());
    }

    function startOf(el) {
        var r = el.getClientRects();
        return pageAt((r.length ? r[0] : el.getBoundingClientRect()).left);
    }

    // The first block on the screen; one that begins there before one that only ends there.
    function first() {
        var all = blocks();
        var w = wide();
        var ends = -1;
        for (var i = 0; i < all.length; i++) {
            var r = all[i].getBoundingClientRect();
            if (way !== TURNED) {
                if (r.bottom > 0) return i;
                continue;
            }
            if (r.right <= 1 || r.left >= w - 1) continue;
            if (startOf(all[i]) === page) return i;
            if (ends < 0) ends = i;
        }
        return Math.max(0, ends);
    }

    function go(to) {
        page = Math.max(0, Math.min(pages - 1, to));
        document.body.style.setProperty('transform', 'translateX(' + -side * page * wide() + 'px)', 'important');
        return page;
    }

    // The page that the last words or picture of the chapter end on.
    function lastPage() {
        var last = 0;
        var walk = document.createTreeWalker(document.body, NodeFilter.SHOW_TEXT);
        var n = document.body;
        while (n.lastChild) n = n.lastChild;
        walk.currentNode = n;
        if (n.nodeType !== 3) n = walk.previousNode();
        for (var range = document.createRange(); n; n = walk.previousNode()) {
            if (!n.data.trim()) continue;
            range.selectNodeContents(n);
            var r = range.getClientRects();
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
        var by = Math.min(window.innerWidth / w, window.innerHeight / h);
        b.style.cssText +=
            ';margin:0!important;position:absolute!important;left:0!important;top:0!important;' +
            'transform-origin:0 0!important;width:' + w + 'px!important;height:' + h + 'px!important;transform:translate(' +
            (window.innerWidth - w * by) / 2 + 'px,' + (window.innerHeight - h * by) / 2 + 'px) scale(' + by + ')!important';
    }

    function room() {
        return Math.max(1, root.scrollHeight - window.innerHeight);
    }

    // Where in the chapter: how far through it, 0 to 1; the name of a spot in it; or null for where it is now.
    function to(at, kept) {
        if (typeof at === 'string') {
            var el = document.getElementById(at) || document.getElementsByName(at)[0];
            if (way !== TURNED) {
                if (el) el.scrollIntoView();
            } else go(el ? startOf(el) : 0);
        } else if (way === TURNED) {
            if (at === null && kept) go(startOf(kept));
            else go(Math.round((at || 0) * (pages - 1)));
        } else if (at !== null) window.scrollTo(0, at * room());
    }

    window.Kue = {
        // Lays the chapter out, and says so under [token] once its letters are in.
        show: function (token, css, how, at) {
            var kept = at === null && way === TURNED ? blocks()[first()] : null;
            var laid = false;
            way = how;
            style('kue-style', css);
            document.body.offsetWidth;
            function done() {
                if (laid) return;
                laid = true;
                window.scrollTo(0, way === SCROLLED ? window.scrollY : 0);
                pages = 1;
                page = Math.min(page, 0);
                var looks = window.getComputedStyle(document.body);
                side = looks.direction === 'rtl' ? -1 : 1;
                if (way === TURNED) {
                    go(0);
                    pages = lastPage() + 1;
                } else if (way === DRAWN) fit();
                else document.body.style.removeProperty('transform');
                to(at, kept);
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
            return go(n);
        },
        to: function (at) {
            to(at, null);
            return page;
        },
        first: first,
        texts: function () {
            return blocks().map(function (el) {
                return el.innerText;
            });
        },
        // Lights block [i]. In pages: the page it begins on, and how far through its words each page after that begins.
        mark: function (i) {
            var old = document.querySelector('.kue-now');
            if (old) old.classList.remove('kue-now');
            var el = blocks()[i];
            if (!el) return null;
            el.classList.add('kue-now');
            if (way !== TURNED) {
                el.scrollIntoView({ block: 'center', behavior: 'smooth' });
                return null;
            }
            var from = startOf(el);
            var rects = el.getClientRects();
            var last = pageAt(rects[rects.length - 1].left);
            var turns = [];
            if (last > from) {
                var walk = document.createTreeWalker(el, NodeFilter.SHOW_TEXT);
                var parts = [];
                var all = 0;
                for (var n = walk.nextNode(); n; n = walk.nextNode()) {
                    parts.push([n, all]);
                    all += n.length;
                }
                var range = document.createRange();
                var on = function (c) {
                    var k = parts.length - 1;
                    while (k > 0 && parts[k][1] > c) k--;
                    range.setStart(parts[k][0], c - parts[k][1]);
                    range.setEnd(parts[k][0], Math.min(parts[k][0].length, c - parts[k][1] + 1));
                    var r = range.getClientRects();
                    return r.length ? pageAt(r[0].left) : -1;
                };
                for (var p = from + 1; p <= last; p++) {
                    var lo = 0;
                    var hi = all - 1;
                    while (lo < hi) {
                        var mid = (lo + hi) >> 1;
                        var at = mid;
                        var got = on(at);
                        while (got < 0 && at < hi) got = on(++at);
                        if (got >= p) hi = mid;
                        else lo = at + 1;
                    }
                    turns.push(lo / Math.max(1, all));
                }
            }
            return { page: from, turns: turns };
        },
    };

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
            KueBook.at(window.scrollY / room());
        }, 250);
    });
})();
