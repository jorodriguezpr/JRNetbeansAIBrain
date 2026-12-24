/* Visual Builder - JR NetBeans AI Brain. Licensed under the Apache License, Version 2.0.
 * The page is a JSON design ("jrbuilder/1"); the IDE turns it into Blade, a controller and routes (no AI). */
(function () {
    'use strict';
    var TOKEN = document.querySelector('meta[name="builder-token"]').content;
    var $ = function (id) { return document.getElementById(id); };

    // ------------------------------------------------------------ the parts

    var FIELD_TYPES = ['text', 'email', 'password', 'number', 'tel', 'url', 'date', 'time', 'datetime', 'textarea',
        'notes', 'select', 'multiselect', 'checkbox', 'checkboxes', 'radio', 'toggle', 'file', 'hidden', 'color'];
    var CHOICE = ['select', 'multiselect', 'checkboxes', 'radio'];
    var CONTAINERS = ['form', 'card', 'row', 'col', 'tabs', 'tab', 'repeater', 'box'];
    var ROW_FIELDS = ['text', 'email', 'number', 'tel', 'url', 'date', 'time', 'datetime', 'select', 'checkbox', 'toggle',
        'hidden', 'color', 'textarea'];
    var opts3 = function () {
        return [{value: 'option_1', label: 'Option 1'}, {value: 'option_2', label: 'Option 2'},
            {value: 'option_3', label: 'Option 3'}];
    };
    var PARTS = {
        text: {g: 'fields', t: 'Text', ic: 'Aa', make: function () { return {type: 'text', label: 'Text'}; }},
        email: {g: 'fields', t: 'Email', ic: '@', make: function () { return {type: 'email', label: 'Email'}; }},
        password: {g: 'fields', t: 'Password', ic: '***', make: function () { return {type: 'password', label: 'Password'}; }},
        number: {g: 'fields', t: 'Number', ic: '123', make: function () { return {type: 'number', label: 'Number'}; }},
        tel: {g: 'fields', t: 'Phone', ic: '#', make: function () { return {type: 'tel', label: 'Phone'}; }},
        url: {g: 'fields', t: 'Web address', ic: 'www', make: function () { return {type: 'url', label: 'Website'}; }},
        date: {g: 'fields', t: 'Date', ic: '31', make: function () { return {type: 'date', label: 'Date'}; }},
        time: {g: 'fields', t: 'Time', ic: '12:00', make: function () { return {type: 'time', label: 'Time'}; }},
        datetime: {g: 'fields', t: 'Date and time', ic: '31 12h', make: function () { return {type: 'datetime', label: 'Date and time'}; }},
        textarea: {g: 'fields', t: 'Text area', ic: '\u00b6', make: function () { return {type: 'textarea', label: 'Description', rows: 3}; }},
        notes: {g: 'fields', t: 'Notes', ic: '\u270e', make: function () { return {type: 'notes', label: 'Notes', rows: 6}; }},
        file: {g: 'fields', t: 'File upload', ic: '\u21e7', make: function () { return {type: 'file', label: 'File'}; }},
        color: {g: 'fields', t: 'Color', ic: '\u25cf', make: function () { return {type: 'color', label: 'Color'}; }},
        hidden: {g: 'fields', t: 'Hidden', ic: '\u2205', make: function () { return {type: 'hidden', name: 'hidden_value', label: 'Hidden value'}; }},
        select: {g: 'choices', t: 'Dropdown', ic: '\u25be', make: function () { return {type: 'select', label: 'Choose', options: opts3()}; }},
        multiselect: {g: 'choices', t: 'Multi-select', ic: '\u2630', make: function () { return {type: 'multiselect', label: 'Choose several', options: opts3()}; }},
        radio: {g: 'choices', t: 'Radio buttons', ic: '\u25c9', make: function () { return {type: 'radio', label: 'Pick one', options: opts3()}; }},
        checkboxes: {g: 'choices', t: 'Checkboxes', ic: '\u2611\u2611', make: function () { return {type: 'checkboxes', label: 'Pick any', options: opts3()}; }},
        checkbox: {g: 'choices', t: 'Checkbox', ic: '\u2611', make: function () { return {type: 'checkbox', label: 'I agree'}; }},
        toggle: {g: 'choices', t: 'Switch', ic: '\u25d0', make: function () { return {type: 'toggle', label: 'Active'}; }},
        form: {g: 'layout', t: 'Form', ic: '\u25a4', make: function () { return {type: 'form', children: [{type: 'submit', text: 'Save'}]}; }},
        card: {g: 'layout', t: 'Card / section', ic: '\u25a2', make: function () { return {type: 'card', title: 'Section', children: []}; }},
        row2: {g: 'layout', t: '2 columns', ic: '\u25ab\u25ab', make: function () { return row(2); }},
        row3: {g: 'layout', t: '3 columns', ic: '\u25ab\u25ab\u25ab', make: function () { return row(3); }},
        tabs: {g: 'layout', t: 'Tabs', ic: '\u2350', make: function () {
            return {type: 'tabs', children: [{type: 'tab', title: 'First', children: []}, {type: 'tab', title: 'Second', children: []}]};
        }},
        divider: {g: 'layout', t: 'Divider', ic: '\u2014', make: function () { return {type: 'divider'}; }},
        repeater: {g: 'layout', t: 'Line items', ic: '\u2261', make: function () {
            return {type: 'repeater', label: 'Lines', min_rows: 1, max_rows: 50, children: [
                {type: 'text', label: 'Description', required: true}, {type: 'number', label: 'Quantity', required: true},
                {type: 'number', label: 'Price', step: '0.01'}]};
        }},
        heading: {g: 'content', t: 'Heading', ic: 'H', make: function () { return {type: 'heading', text: 'Heading', level: 2}; }},
        paragraph: {g: 'content', t: 'Paragraph', ic: '\u00b6', make: function () { return {type: 'paragraph', text: 'Some text for the people who fill in the form.'}; }},
        alert: {g: 'content', t: 'Message box', ic: '!', make: function () { return {type: 'alert', text: 'Important information.', style: 'info'}; }},
        table: {g: 'content', t: 'Table', ic: '\u25a6', make: function () {
            return {type: 'table', title: '', model: '', columns: [{field: 'id', label: 'ID'}, {field: 'name', label: 'Name'}], per_page: 15};
        }},
        submit: {g: 'content', t: 'Submit button', ic: '\u23ce', make: function () { return {type: 'submit', text: 'Save', style: 'primary'}; }},
        button: {g: 'content', t: 'Button / link', ic: '\u25ad', make: function () { return {type: 'button', text: 'Cancel', style: 'secondary', action: 'link', href: '/'}; }},
        html: {g: 'content', t: 'Blade code', ic: '</>', make: function () { return {type: 'html', html: '<p>{{ __(\'Your Blade here\') }}</p>'}; }}
    };
    function row(n) {
        var cols = [];
        for (var k = 0; k < n; k++) {
            cols.push({type: 'col', span: 12 / n, children: []});
        }
        return {type: 'row', children: cols};
    }
    var KIND = {text: 'Text', email: 'Email', password: 'Password', number: 'Number', tel: 'Phone', url: 'Web address',
        date: 'Date', time: 'Time', datetime: 'Date and time', textarea: 'Text area', notes: 'Notes', select: 'Dropdown',
        multiselect: 'Multi-select', checkbox: 'Checkbox', checkboxes: 'Checkboxes', radio: 'Radio buttons', toggle: 'Switch',
        file: 'File upload', hidden: 'Hidden', color: 'Color', form: 'Form', card: 'Card', row: 'Columns', col: 'Column',
        tabs: 'Tabs', tab: 'Tab', repeater: 'Line items', html: 'Blade code', box: 'Block', tabnav: 'Tab headers',
        include: 'Include', heading: 'Heading', paragraph: 'Paragraph', divider: 'Divider', alert: 'Message box',
        table: 'Table', submit: 'Submit button', button: 'Button'};

    // ------------------------------------------------------------ state

    var design = null;
    var server = {};
    var selId = null;
    var history = [];
    var hpos = -1;
    var activeTab = {};
    var codeKind = '';
    var lastPreview = null;
    var dirty = false;
    var seq = 0;
    var previewTimer = null;
    var dragData = null;
    var lastLinkSig = '';
    var handwritten = false;

    function newId() {
        seq += 1;
        return 'c' + Date.now().toString(36).slice(-5) + seq;
    }

    function api(call, body) {
        return fetch('/api/' + call, {
            method: 'POST',
            headers: {'Content-Type': 'application/json', 'X-Builder-Token': TOKEN},
            body: JSON.stringify(body || {})
        }).then(function (r) {
            if (!r.ok) {
                throw new Error('The IDE refused the call (' + r.status + '). Open the builder again from NetBeans.');
            }
            return r.json();
        }).then(function (j) {
            if (j.error) {
                throw new Error(j.error);
            }
            return j;
        });
    }

    function status(text, kind) {
        var s = $('status');
        s.textContent = text;
        s.className = 'status' + (kind ? ' ' + kind : '');
    }

    function fail(e) {
        status(e.message || String(e), 'err');
    }

    function esc(s) {
        return String(s == null ? '' : s).replace(/&/g, '&amp;').replace(/</g, '&lt;').replace(/>/g, '&gt;')
            .replace(/"/g, '&quot;');
    }

    function slug(s, sep) {
        var t = String(s || '').normalize('NFD').replace(/[\u0300-\u036f]/g, '')
            .replace(/([a-z0-9])([A-Z])/g, '$1 $2').toLowerCase().replace(/[^a-z0-9]+/g, ' ').trim();
        return t.replace(/ /g, sep || '_');
    }

    // ------------------------------------------------------------ tree helpers

    function kids(n) {
        return n.type ? (n.children || (n.children = [])) : (n.items || (n.items = []));
    }

    function walk(n, fn, parent) {
        var list = kids(n);
        for (var k = 0; k < list.length; k++) {
            if (fn(list[k], list, k, n) === false) {
                return false;
            }
            if ((CONTAINERS.indexOf(list[k].type) >= 0 || list[k].type === 'include' && list[k].open)
                && walk(list[k], fn, n) === false) {
                return false;
            }
        }
        return true;
    }

    function find(id) {
        var out = null;
        walk(design, function (node, list, k, parent) {
            if (node.id === id) {
                out = {node: node, list: list, index: k, parent: parent};
                return false;
            }
        });
        return out;
    }

    function contains(node, id) {
        if (!node || CONTAINERS.indexOf(node.type) < 0 && !(node.type === 'include' && node.open)) {
            return false;
        }
        var hit = false;
        walk(node, function (n) {
            if (n.id === id) {
                hit = true;
                return false;
            }
        });
        return hit;
    }

    function fieldNames(except) {
        var names = {};
        walk(design, function (n, list, k, parent) {
            if (FIELD_TYPES.indexOf(n.type) >= 0 && n !== except && n.name && parent.type !== 'repeater') {
                names[n.name] = true;
            }
        });
        return names;
    }

    function uniqueName(base, node) {
        var names = fieldNames(node);
        var b = base || 'field';
        if (/^[0-9]/.test(b)) {
            b = 'f_' + b;
        }
        var name = b;
        for (var k = 2; names[name]; k++) {
            name = b + '_' + k;
        }
        return name;
    }

    /** Ids and names for a new part and everything in it. */
    var AIRE_TYPES = FIELD_TYPES.concat(['form', 'submit', 'button']);

    /** Parts made in this builder session: only their names follow their labels. */
    var madeHere = {};

    function prepare(n) {
        n.id = newId();
        madeHere[n.id] = true;
        if (design && design.aire && AIRE_TYPES.indexOf(n.type) >= 0 && n.type !== 'hidden' && n.aire === undefined) {
            n.aire = design.aire === 'component' && n.type === 'form' ? 'facade' : design.aire;
        }
        if (FIELD_TYPES.indexOf(n.type) >= 0 && !n.name) {
            n.name = uniqueName(slug(n.label), n);
        }
        if (CONTAINERS.indexOf(n.type) >= 0) {
            kids(n).forEach(prepare);
        }
        return n;
    }

    function inForm(info) {
        var hit = false;
        walk(design, function (n) {
            if (n.type === 'form' && (n === info || contains(n, info.id))) {
                hit = true;
                return false;
            }
        });
        return hit;
    }

    // ------------------------------------------------------------ history

    function snapshot() {
        var s = JSON.stringify(design);
        if (hpos >= 0 && history[hpos] === s) {
            return;
        }
        history = history.slice(0, hpos + 1);
        history.push(s);
        if (history.length > 200) {
            history.shift();
        }
        hpos = history.length - 1;
        updateButtons();
    }

    function undo() {
        if (hpos > 0) {
            hpos -= 1;
            design = JSON.parse(history[hpos]);
            changed(false);
        }
    }

    function redo() {
        if (hpos < history.length - 1) {
            hpos += 1;
            design = JSON.parse(history[hpos]);
            changed(false);
        }
    }

    function updateButtons() {
        $('btnUndo').disabled = hpos <= 0;
        $('btnRedo').disabled = hpos >= history.length - 1;
    }

    /** After every change: draw, remember (history), and ask the IDE for the Blade. */
    function changed(remember) {
        if (remember !== false) {
            snapshot();
        }
        dirty = true;
        render();
        renderProps();
        renderPage();
        updateButtons();
        schedulePreview();
    }

    function setDesign(d, message) {
        design = d;
        $('appUrl').value = '';
        if (appVisible()) {
            $('appUrl').value = defaultAppUrl();
            reloadApp();
        }
        selId = null;
        activeTab = {};
        changed(true);
        if (message) {
            status(message, 'ok');
        }
    }

    // ------------------------------------------------------------ the canvas

    function render() {
        var canvas = $('canvas');
        var scroll = canvas.scrollTop;
        canvas.innerHTML = '';
        var sheet = document.createElement('div');
        sheet.className = 'sheet';
        sheet.appendChild(list(kids(design), 'page'));
        canvas.appendChild(sheet);
        canvas.scrollTop = scroll;
        $('pageTitle').value = design.title || '';
    }

    function list(arr, kind) {
        var el = document.createElement('div');
        el.className = 'list' + (arr.length ? '' : ' empty');
        el._arr = arr;
        el._kind = kind;
        if (!arr.length) {
            el.textContent = kind === 'page' ? 'Drag a Form here (or any part) to start' : 'Drop parts here';
        }
        arr.forEach(function (n) {
            el.appendChild(node(n));
        });
        el.addEventListener('dragover', onDragOver);
        el.addEventListener('dragleave', function (e) {
            if (!el.contains(e.relatedTarget)) {
                clearMarks();
            }
        });
        el.addEventListener('drop', onDrop);
        return el;
    }

    function node(n) {
        var el = document.createElement('div');
        var container = CONTAINERS.indexOf(n.type) >= 0 || n.type === 'include' && !!n.open;
        el.className = 'node' + (container ? ' container ' + n.type + '-node' : '')
            + (n.type === 'submit' || n.type === 'button' ? ' inline-node' : '') + (n.id === selId ? ' sel' : '');
        el.dataset.id = n.id;
        if (n.type !== 'col' && n.type !== 'tab') {
            el.draggable = true;
            el.addEventListener('dragstart', function (e) {
                e.stopPropagation();
                dragData = 'move:' + n.id;
                e.dataTransfer.setData('text/plain', dragData);
                e.dataTransfer.effectAllowed = 'move';
            });
            el.addEventListener('dragend', clearMarks);
        }
        var kind = document.createElement('span');
        kind.className = 'kind';
        kind.textContent = KIND[n.type] + (n.name ? ' \u00b7 ' + n.name : '') + (n.aire && n.aire !== 'false' ? ' \u00b7 Aire' : '');
        el.appendChild(kind);
        var links = jsLinks(n.id);
        if (links.length) {
            var jb = document.createElement('span');
            jb.className = 'jsbadge';
            jb.textContent = '\u26a1 ' + links.map(function (l) { return l.event; }).filter(function (v, i, a) {
                return a.indexOf(v) === i;
            }).join(', ');
            jb.title = links.map(function (l) { return l.event + ' \u2192 ' + l.handler + (l.line ? ' (' + l.file + ':' + l.line + ')' : ''); }).join('\n');
            el.appendChild(jb);
        }
        if (n.type !== 'col' && n.type !== 'tab') {
            var tools = document.createElement('div');
            tools.className = 'tools';
            tools.appendChild(tool('\u2195', 'Drag to move', null, 'grip'));
            tools.appendChild(tool('\u2191', 'Move up (Alt+Up)', function () { move(n.id, -1); }));
            tools.appendChild(tool('\u2193', 'Move down (Alt+Down)', function () { move(n.id, 1); }));
            tools.appendChild(tool('</>', 'Edit code', function () { select(n.id); showPartCode(n); }, 'codetool'));
            tools.appendChild(tool('\u29c9', 'Copy (Ctrl+D)', function () { duplicate(n.id); }));
            tools.appendChild(tool('\u2715', 'Remove (Del)', function () { remove(n.id); }));
            el.appendChild(tools);
        }
        el.addEventListener('click', function (e) {
            e.stopPropagation();
            select(n.id);
        });
        if (n.type === 'form' || n.type === 'card') {
            var t = document.createElement('div');
            t.className = 'ctitle';
            t.innerHTML = n.type === 'form' ? '<span class="muted">Form</span>' : '<span data-inline="title">'
                + esc(n.title || 'Section') + '</span>';
            el.appendChild(t);
            el.appendChild(list(kids(n), n.type));
        } else if (n.type === 'row') {
            var box = document.createElement('div');
            box.className = 'rowbox';
            kids(n).forEach(function (c) {
                var ce = node(c);
                ce.style.flexGrow = c.span || 6;
                ce.appendChild(list(kids(c), 'col'));
                box.appendChild(ce);
            });
            el.appendChild(box);
        } else if (n.type === 'tabs') {
            var tabs = kids(n);
            var at = Math.min(activeTab[n.id] || 0, Math.max(0, tabs.length - 1));
            var head = document.createElement('div');
            head.className = 'tabhead';
            tabs.forEach(function (tab, k) {
                var s = document.createElement('span');
                s.className = k === at ? 'on' : '';
                s.textContent = tab.title || 'Tab ' + (k + 1);
                s.addEventListener('click', function (e) {
                    e.stopPropagation();
                    activeTab[n.id] = k;
                    selId = tab.id;
                    render();
                    renderProps();
                });
                head.appendChild(s);
            });
            var add = document.createElement('span');
            add.className = 'add';
            add.textContent = '+ tab';
            add.title = 'Add a tab';
            add.addEventListener('click', function (e) {
                e.stopPropagation();
                tabs.push(prepare({type: 'tab', title: 'Tab ' + (tabs.length + 1), children: []}));
                activeTab[n.id] = tabs.length - 1;
                changed();
            });
            head.appendChild(add);
            el.appendChild(head);
            if (tabs[at]) {
                el.appendChild(list(kids(tabs[at]), 'tab'));
            }
        } else if (n.type === 'box') {
            var bt = document.createElement('div');
            bt.className = 'boxtag';
            var cls = (n.attrs && n.attrs['class']) || '';
            bt.textContent = '<' + (n.tag || 'div') + (n.attrs && n.attrs.id ? ' #' + n.attrs.id : '') + (cls ? ' .' + cls.split(/\s+/).slice(0, 4).join('.') : '') + '>';
            el.appendChild(bt);
            var bl = list(kids(n), 'box');
            if (/(^|\s)(row|d-flex|flex|grid)(\s|$)/.test(cls)) {
                bl.classList.add('boxrow');
            }
            el.appendChild(bl);
            var span = /(?:^|\s)col(?:-\w+)?-(\d{1,2})(?:\s|$)/.exec(cls);
            if (span) {
                el.style.flexGrow = span[1];
                el.style.flexBasis = '0';
            }
        } else if (n.type === 'include' && n.open) {
            el.classList.add('include-node', 'include-open');
            var ot = document.createElement('div');
            ot.className = 'ctitle';
            var file = (n.include_design && n.include_design.source_view) || n.view;
            ot.innerHTML = '<span class="muted">@include</span> ' + esc(n.view) + ' <span class="muted">\u00b7 editing ' + esc(file)
                + ' here (Build page and Live write it too)</span>';
            el.appendChild(ot);
            el.appendChild(list(kids(n), 'include'));
        } else if (n.type === 'include') {
            el.classList.add('include-node');
            var info = (lastPreview && lastPreview.includes && lastPreview.includes[n.view]) || null;
            var it = document.createElement('div');
            it.className = 'ctitle';
            it.innerHTML = '<span class="muted">@include</span> ' + esc(n.view) + (info && info.missing ? ' <span class="req">(file not found)</span>'
                : ' <span class="muted">\u00b7 double-click to edit it here</span>');
            el.appendChild(it);
            var body = document.createElement('div');
            body.className = 'pv incbody';
            if (info && info.items) {
                body.appendChild(staticList(info.items, 0));
            } else if (!info) {
                body.textContent = 'Reading the included file ...';
            }
            el.appendChild(body);
            el.addEventListener('dblclick', function (e) {
                e.stopPropagation();
                if (!(info && info.missing)) {
                    editHere(n);
                }
            });
        } else if (n.type === 'repeater') {
            var rt = document.createElement('div');
            rt.className = 'ctitle';
            rt.innerHTML = '<span data-inline="label">' + esc(n.label || 'Lines') + '</span> <span class="muted">\u00b7 line items'
                + (n.model ? ' saved as ' + esc(n.model) : '') + ' \u00b7 drop the fields of one line here</span>';
            el.appendChild(rt);
            var rl = list(kids(n), 'repeater');
            rl.classList.add('rowlist');
            el.appendChild(rl);
        } else if (!container) {
            var pv = document.createElement('div');
            pv.className = 'pv';
            pv.innerHTML = preview(n);
            el.appendChild(pv);
            el.addEventListener('dblclick', function (e) {
                e.stopPropagation();
                if (n.type === 'html') {
                    select(n.id);
                    showBlade(n);
                } else {
                    inline(el, n);
                }
            });
        }
        if (n.type === 'card') {
            el.addEventListener('dblclick', function (e) {
                if (e.target.dataset && e.target.dataset.inline) {
                    e.stopPropagation();
                    inline(el, n);
                }
            });
        }
        return el;
    }

    function jsLinks(id) {
        return (lastPreview && lastPreview.js && lastPreview.js.links && lastPreview.js.links[id]) || [];
    }

    /**
     * Blade code drawn as the HTML it holds (scripts, event handlers and Blade left out: {{ }} shows as ...), with
     * its code a click away. Only a look: the App tab shows the real page.
     */
    function rawHtml(code) {
        var text = code.replace(/\{\{--[\s\S]*?--\}\}/g, '').replace(/\{!!?[\s\S]*?!?!?\}\}/g, '\u2026')
            .replace(/\{\{[\s\S]*?\}\}/g, '\u2026').replace(/^\s*@\w+.*$/gm, '').replace(/@\w+\([^)]*\)/g, '');
        var tpl = document.createElement('template');
        tpl.innerHTML = text;
        tpl.content.querySelectorAll('script, style, iframe, object, embed, link, meta, base, form').forEach(function (x) {
            if (x.tagName === 'FORM') {
                var div = document.createElement('div');
                while (x.firstChild) {
                    div.appendChild(x.firstChild);
                }
                x.replaceWith(div);
            } else {
                x.remove();
            }
        });
        tpl.content.querySelectorAll('*').forEach(function (x) {
            Array.prototype.slice.call(x.attributes).forEach(function (a) {
                var nm = a.name.toLowerCase();
                if (nm.indexOf('on') === 0 || nm === 'src' || nm === 'srcset' || nm === 'style' || nm.charAt(0) === '@'
                    || nm.charAt(0) === ':' || nm.indexOf('x-') === 0 || nm.indexOf('wire:') === 0
                    || nm === 'href' && /^\s*javascript:/i.test(a.value)) {
                    x.removeAttribute(a.name);
                }
            });
        });
        var holder = document.createElement('div');
        holder.appendChild(tpl.content);
        var shown = holder.innerHTML.trim();
        if (!shown.replace(/<[^>]*>/g, '').trim() && !/<(table|img|hr|input|select|button)/i.test(shown)) {
            return '<pre class="code">' + esc(code) + '</pre>';
        }
        return '<div class="rawhtml" title="Blade code (drawn as HTML here). Double-click to edit its code.">' + shown + '</div>';
    }

    /** The parts of an included file, as they look (not editable here: double-click the include to edit its file). */
    function staticList(items, depth) {
        var box = document.createElement('div');
        (items || []).forEach(function (n) {
            box.appendChild(staticNode(n, depth));
        });
        return box;
    }

    function staticNode(n, depth) {
        var el = document.createElement('div');
        el.className = 'snode';
        var t = n.type;
        if (t === 'tabs') {
            var head = document.createElement('div');
            head.className = 'tabhead';
            var panes = [];
            (n.children || []).forEach(function (tab, k) {
                var h = document.createElement('span');
                h.textContent = tab.title || 'Tab';
                h.className = k === 0 ? 'on' : '';
                var pane = staticList(tab.children, depth);
                pane.hidden = k !== 0;
                panes.push(pane);
                h.addEventListener('click', function (e) {
                    e.stopPropagation();
                    head.querySelectorAll('span').forEach(function (x) { x.className = ''; });
                    h.className = 'on';
                    panes.forEach(function (p, i) { p.hidden = i !== k; });
                });
                head.appendChild(h);
            });
            el.appendChild(head);
            panes.forEach(function (p) { el.appendChild(p); });
        } else if (t === 'include') {
            var info = lastPreview && lastPreview.includes && lastPreview.includes[n.view];
            el.innerHTML = '<div class="muted" style="font-size:11px">@include ' + esc(n.view) + '</div>';
            if (info && info.items && depth < 3) {
                el.appendChild(staticList(info.items, depth + 1));
            }
        } else if (t === 'row' || t === 'box' && /(^|\s)(row|d-flex|flex)(\s|$)/.test((n.attrs && n.attrs['class']) || '')) {
            el.className = 'snode srow';
            (n.children || []).forEach(function (c) {
                var ce = staticNode(c, depth);
                var cls = (c.attrs && c.attrs['class']) || '';
                var span = c.span || (/(?:^|\s)col(?:-\w+)?-(\d{1,2})(?:\s|$)/.exec(cls) || [])[1] || 6;
                ce.style.flex = span + ' 1 0';
                el.appendChild(ce);
            });
        } else if (CONTAINERS.indexOf(t) >= 0) {
            if (t === 'form' || t === 'card') {
                el.className = 'snode sbox' + (t === 'form' ? ' sform' : '');
            }
            if (t === 'card' && n.title) {
                var ct = document.createElement('div');
                ct.className = 'ctitle';
                ct.textContent = n.title;
                el.appendChild(ct);
            }
            el.appendChild(staticList(n.children, depth));
        } else {
            el.innerHTML = preview(n);
        }
        return el;
    }

    var openedAt = {};

    function includeFile(view) {
        return view.replace('::', '/').replace(/\./g, '/') + '.blade.php';
    }

    /** Opens an included file inside this page: its parts become editable here, and building writes its file too. */
    function editHere(n, quiet) {
        return api('import', {view: includeFile(n.view)}).then(function (r) {
            var d = r.design;
            var taken = {};
            walk(design, function (x) { taken[x.id] = true; });
            var renamed = {};
            var renew = function (x) {
                if (!x.id || taken[x.id]) {
                    var old = x.id;
                    x.id = newId();
                    if (old) {
                        renamed[old] = x.id;
                    }
                }
                taken[x.id] = true;
                (x.children || []).forEach(renew);
            };
            (d.items || []).forEach(renew);
            var fixRefs = function (x) {
                if (x.type === 'tabnav' && renamed[x['for']]) {
                    x['for'] = renamed[x['for']];
                }
                (x.children || []).forEach(fixRefs);
            };
            (d.items || []).forEach(fixRefs);
            n.children = d.items || [];
            n.open = true;
            var meta = JSON.parse(JSON.stringify(d));
            delete meta.items;
            n.include_design = meta;
            openedAt[n.id] = JSON.stringify(n.children);
            if (!quiet) {
                selId = n.id;
                changed();
                status('Editing ' + includeFile(n.view) + ' here. Build page (or Live) writes it with the page.', 'ok');
            }
        });
    }

    function closeHere(n) {
        if (openedAt[n.id] !== undefined && openedAt[n.id] !== JSON.stringify(n.children)
            && !window.confirm('The changes to ' + includeFile(n.view) + ' are written only by Build page or Live. Close it '
                + 'and leave them out?')) {
            return;
        }
        delete n.children;
        delete n.open;
        delete n.include_design;
        delete openedAt[n.id];
        changed();
    }

    function editAllHere() {
        var closed = [];
        walk(design, function (x) {
            var info = lastPreview && lastPreview.includes && lastPreview.includes[x.view];
            if (x.type === 'include' && !x.open && !(info && info.missing)) {
                closed.push(x);
            }
        });
        if (!closed.length) {
            status('No included file to open here.');
            return;
        }
        status('Opening ' + closed.length + ' included files here ...');
        closed.reduce(function (p, x) {
            return p.then(function () { return editHere(x, true).catch(function () {}); });
        }, Promise.resolve()).then(function () {
            changed();
            status('Editing ' + closed.length + ' included files in this page. Build page (or Live) writes each to its own file.', 'ok');
        });
    }

    function openInclude(view) {
        if (!confirmLose()) {
            return;
        }
        api('import', {view: view.replace('::', '/').replace(/\./g, '/') + '.blade.php'}).then(function (r) {
            setDesign(r.design, r.message);
            dirty = false;
        }).catch(fail);
    }

    function tool(text, title, fn, cls) {
        var b = document.createElement('button');
        b.type = 'button';
        b.textContent = text;
        b.title = title;
        if (cls) {
            b.className = cls;
        }
        if (fn) {
            b.addEventListener('click', function (e) {
                e.stopPropagation();
                fn();
            });
        }
        return b;
    }

    function label(n) {
        return '<label class="fl"><span data-inline="label">' + esc(n.label || n.name || '') + '</span>'
            + (n.required ? ' <span class="req">*</span>' : '') + '</label>';
    }

    function help(n) {
        return n.help ? '<div class="help">' + esc(n.help) + '</div>' : '';
    }

    function optionsOf(n) {
        if (n.options_expr) {
            return [{value: '', label: '(options from ' + n.options_expr + ')'}];
        }
        if (n.source && n.source.model) {
            return [{value: '', label: '(' + n.source.model + ': ' + (n.source.label || 'name') + ')'}];
        }
        return n.options || [];
    }

    function preview(n) {
        var t = n.type;
        var ph = n.placeholder ? ' placeholder="' + esc(n.placeholder) + '"' : '';
        var val = n['default'] ? ' value="' + esc(n['default']) + '"' : '';
        switch (t) {
            case 'textarea':
            case 'notes':
                return label(n) + '<textarea rows="' + (n.rows || 3) + '"' + ph + '>' + esc(n['default'] || '')
                    + '</textarea>' + help(n);
            case 'select':
                return label(n) + '<select><option>' + esc(n.placeholder || 'Choose...') + '</option>'
                    + optionsOf(n).map(function (o) { return '<option>' + esc(o.label) + '</option>'; }).join('')
                    + '</select>' + help(n);
            case 'multiselect':
                return label(n) + '<select multiple size="3">' + optionsOf(n).map(function (o) {
                    return '<option>' + esc(o.label) + '</option>';
                }).join('') + '</select>' + help(n);
            case 'checkbox':
                return '<div class="choice"><input type="checkbox"' + (/^(1|true|yes|on)$/i.test(n['default'] || '')
                    ? ' checked' : '') + '><span data-inline="label">' + esc(n.label) + '</span>'
                    + (n.required ? ' <span class="req">*</span>' : '') + '</div>' + help(n);
            case 'toggle':
                return '<div class="choice"><span class="switch"></span><span data-inline="label">' + esc(n.label)
                    + '</span></div>' + help(n);
            case 'checkboxes':
            case 'radio':
                return label(n) + optionsOf(n).map(function (o) {
                    return '<div class="choice"><input type="' + (t === 'radio' ? 'radio' : 'checkbox') + '">'
                        + esc(o.label) + '</div>';
                }).join('') + help(n);
            case 'file':
                return label(n) + '<input type="file"' + (n.multiple ? ' multiple' : '') + '>' + help(n);
            case 'hidden':
                return '<div class="hiddenf">Hidden field: ' + esc(n.name) + (n['default'] ? ' = ' + esc(n['default']) : '')
                    + '</div>';
            case 'color':
                return label(n) + '<input type="color" value="' + esc(n['default'] || '#4f46e5') + '">' + help(n);
            case 'heading':
                var lv = Math.max(2, Math.min(4, n.level || 2));
                return '<h' + lv + ' data-inline="text">' + esc(n.text) + '</h' + lv + '>';
            case 'paragraph':
                return '<p data-inline="text">' + esc(n.text).replace(/\n/g, '<br>') + '</p>';
            case 'divider':
                return '<hr>';
            case 'html':
                return rawHtml(n.html || '');
            case 'tabnav':
                var owner = find(n['for']);
                return '<div class="tabnavpv">' + (owner ? kids(owner.node).map(function (t) {
                    return '<span>' + esc(t.title || 'Tab') + '</span>';
                }).join('') : '<span>tabs</span>') + '</div><div class="help">The headers of the tabs part (kept here, where the page has them).</div>';
            case 'alert':
                return '<div class="alert ' + esc(n.style || 'info') + '" data-inline="text">' + esc(n.text) + '</div>';
            case 'submit':
            case 'button':
                return '<span class="btn ' + esc(n.style || (t === 'submit' ? 'primary' : 'secondary')) + '" data-inline="text">'
                    + esc(n.text) + '</span>';
            case 'table':
                var cols = n.columns || [];
                var body = '';
                for (var r = 0; r < 2; r++) {
                    body += '<tr>' + cols.map(function () { return '<td class="muted">\u2026</td>'; }).join('') + '</tr>';
                }
                return (n.title ? '<h3>' + esc(n.title) + '</h3>' : '') + '<table><thead><tr>' + cols.map(function (c) {
                    return '<th>' + esc(c.label || c.field) + '</th>';
                }).join('') + '</tr></thead><tbody>' + body + '</tbody></table>'
                    + '<div class="help">' + (n.model ? 'Rows of ' + esc(n.model) + (n.per_page ? ', ' + n.per_page + ' a page' : '')
                    : 'Choose a model for the rows (Part tab)') + '</div>';
            case 'datetime':
                return label(n) + '<input type="datetime-local"' + val + '>' + help(n);
            default:
                return label(n) + '<input type="' + esc(t) + '"' + ph + val + '>' + help(n);
        }
    }

    /** Double-click: change the label (or text) on the canvas. */
    function inline(el, n) {
        var target = el.querySelector('[data-inline]');
        if (!target) {
            return;
        }
        var key = target.dataset.inline;
        var pv = el.querySelector('.pv');
        if (pv) {
            pv.style.pointerEvents = 'auto';
        }
        target.contentEditable = 'true';
        target.classList.add('edit-inline');
        target.focus();
        document.getSelection().selectAllChildren(target);
        var done = function (save) {
            target.removeEventListener('blur', onBlur);
            target.contentEditable = 'false';
            var text = target.innerText.trim();
            if (save && text && text !== n[key]) {
                renameAuto(n, key, text);
                n[key] = text;
                changed();
            } else {
                render();
            }
        };
        var onBlur = function () { done(true); };
        target.addEventListener('blur', onBlur);
        target.addEventListener('keydown', function (e) {
            if (e.key === 'Enter' && !(n.type === 'paragraph' && e.shiftKey)) {
                e.preventDefault();
                target.blur();
            } else if (e.key === 'Escape') {
                target.removeEventListener('blur', onBlur);
                done(false);
            }
            e.stopPropagation();
        });
    }

    /** A field whose name came from its label gets the new label's name. */
    function renameAuto(n, key, text) {
        // the name of a field read from a file is what its controller expects: it never changes by itself
        if (!madeHere[n.id]) {
            return;
        }
        if (key === 'label' && FIELD_TYPES.indexOf(n.type) >= 0 && (!n.name || n.name === slug(n.label)
            || n.name.replace(/_\d+$/, '') === slug(n.label))) {
            n.name = uniqueName(slug(text), n);
        }
    }

    // ------------------------------------------------------------ drag and drop

    function clearMarks() {
        document.querySelectorAll('.drop-mark').forEach(function (m) { m.remove(); });
        document.querySelectorAll('.list.over').forEach(function (m) { m.classList.remove('over'); });
    }

    function dropIndex(listEl, y, x) {
        var nodes = Array.prototype.filter.call(listEl.children, function (c) { return c.classList.contains('node'); });
        var across = listEl.classList.contains('rowlist');
        for (var k = 0; k < nodes.length; k++) {
            var r = nodes[k].getBoundingClientRect();
            if (across ? (y < r.bottom && x < r.left + r.width / 2) || y < r.top : y < r.top + r.height / 2) {
                return {index: k, before: nodes[k]};
            }
        }
        return {index: nodes.length, before: null};
    }

    function onDragOver(e) {
        var el = e.currentTarget;
        if (!dragData) {
            return;
        }
        e.preventDefault();
        e.stopPropagation();
        e.dataTransfer.dropEffect = dragData.indexOf('move:') === 0 ? 'move' : 'copy';
        clearMarks();
        el.classList.add('over');
        if (!el._arr.length) {
            return;
        }
        var at = dropIndex(el, e.clientY, e.clientX);
        var mark = document.createElement('div');
        mark.className = 'drop-mark';
        el.insertBefore(mark, at.before);
    }

    function onDrop(e) {
        var el = e.currentTarget;
        e.preventDefault();
        e.stopPropagation();
        var data = dragData || e.dataTransfer.getData('text/plain');
        clearMarks();
        dragData = null;
        if (!data) {
            return;
        }
        var arr = el._arr;
        var at = dropIndex(el, e.clientY, e.clientX).index;
        var n;
        var info = null;
        if (data.indexOf('new:') === 0) {
            var part = PARTS[data.slice(4)];
            if (!part) {
                return;
            }
            n = prepare(part.make());
        } else {
            info = find(data.slice(5));
            if (!info) {
                return;
            }
            n = info.node;
            if (n === findOwner(arr) || isInside(arr, n)) {
                status('A part cannot go inside itself.', 'err');
                return;
            }
        }
        var owner = findOwner(arr);
        if (owner && owner.type === 'repeater') {
            if (ROW_FIELDS.indexOf(n.type) < 0) {
                status('Line items hold simple fields (text, number, date, dropdown, checkbox ...).', 'err');
                return;
            }
            var taken = {};
            arr.forEach(function (x) { if (x !== n) { taken[x.name] = true; } });
            var base = (n.name || slug(n.label) || 'field').replace(/_\d+$/, '');
            n.name = base;
            for (var q = 2; taken[n.name]; q++) {
                n.name = base + '_' + q;
            }
        }
        if ((n.type === 'form' || hasForm(n)) && listInForm(arr)) {
            status('A form cannot be inside another form: use a card to group the fields.', 'err');
            return;
        }
        if (info) {
            if (info.list === arr && info.index < at) {
                at -= 1;
            }
            info.list.splice(info.index, 1);
        }
        arr.splice(at, 0, n);
        selId = n.id;
        changed();
        if (FIELD_TYPES.indexOf(n.type) >= 0 && !listInForm(arr)) {
            status('Fields outside a form are shown but not sent: put them inside a Form to save them.', 'err');
        }
    }

    function hasForm(n) {
        var hit = false;
        if (CONTAINERS.indexOf(n.type) >= 0) {
            walk(n, function (x) {
                if (x.type === 'form') {
                    hit = true;
                    return false;
                }
            });
        }
        return hit;
    }

    /** The node that owns a list (null for the page). */
    function findOwner(arr) {
        var owner = null;
        walk(design, function (n) {
            if (n.children === arr) {
                owner = n;
                return false;
            }
        });
        return owner;
    }

    function isInside(arr, n) {
        var owner = findOwner(arr);
        return owner !== null && contains(n, owner.id);
    }

    function listInForm(arr) {
        var owner = findOwner(arr);
        if (owner === null) {
            return false;
        }
        return owner.type === 'form' || inForm(owner);
    }

    // ------------------------------------------------------------ editing

    function select(id) {
        selId = id;
        document.querySelectorAll('.node.sel').forEach(function (e) { e.classList.remove('sel'); });
        var el = document.querySelector('.node[data-id="' + id + '"]');
        if (el) {
            el.classList.add('sel');
        }
        showTab('props');
        renderProps();
    }

    function remove(id) {
        var info = find(id);
        if (!info) {
            return;
        }
        info.list.splice(info.index, 1);
        if (selId === id) {
            selId = null;
        }
        changed();
    }

    function duplicate(id) {
        var info = find(id);
        if (!info) {
            return;
        }
        var copy = JSON.parse(JSON.stringify(info.node));
        var renew = function (n) {
            n.id = newId();
            if (FIELD_TYPES.indexOf(n.type) >= 0) {
                n.name = uniqueName((n.name || slug(n.label)).replace(/_\d+$/, ''), null);
            }
            (n.children || []).forEach(renew);
        };
        renew(copy);
        info.list.splice(info.index + 1, 0, copy);
        selId = copy.id;
        changed();
    }

    function move(id, dir) {
        var info = find(id);
        if (!info) {
            return;
        }
        var to = info.index + dir;
        if (to < 0 || to >= info.list.length) {
            return;
        }
        info.list.splice(info.index, 1);
        info.list.splice(to, 0, info.node);
        changed();
    }

    // ------------------------------------------------------------ the Part tab

    function prop(box, key, title, kind, n, extra) {
        var wrap = document.createElement('div');
        wrap.className = 'prop' + (kind === 'check' ? ' check' : '');
        var input;
        if (kind === 'check') {
            var l = document.createElement('label');
            input = document.createElement('input');
            input.type = 'checkbox';
            input.checked = !!n[key];
            l.appendChild(input);
            l.appendChild(document.createTextNode(title));
            wrap.appendChild(l);
            input.addEventListener('change', function () {
                n[key] = input.checked;
                changed();
            });
        } else {
            var lab = document.createElement('label');
            lab.textContent = title;
            wrap.appendChild(lab);
            if (kind === 'select') {
                input = document.createElement('select');
                extra.choices.forEach(function (c) {
                    var o = document.createElement('option');
                    o.value = c[0];
                    o.textContent = c[1];
                    input.appendChild(o);
                });
                input.value = n[key] == null ? '' : String(n[key]);
            } else if (kind === 'area') {
                input = document.createElement('textarea');
                input.rows = (extra && extra.rows) || 4;
                input.value = extra && extra.get ? extra.get() : (n[key] || '');
            } else {
                input = document.createElement('input');
                input.type = kind === 'number' ? 'number' : 'text';
                input.value = n[key] == null ? '' : n[key];
                if (extra && extra.list) {
                    input.setAttribute('list', extra.list);
                }
            }
            wrap.appendChild(input);
            var apply = function (remember) {
                var v = input.value;
                if (extra && extra.set) {
                    extra.set(v);
                } else if (kind === 'number') {
                    if (v === '') {
                        delete n[key];
                    } else {
                        n[key] = Number(v);
                    }
                } else {
                    if (key === 'label') {
                        renameAuto(n, key, v);
                    }
                    n[key] = key === 'name' ? slug(v) : v;
                }
                if (remember) {
                    changed();
                } else {
                    dirty = true;
                    render();
                    schedulePreview();
                }
            };
            input.addEventListener(kind === 'select' ? 'change' : 'input', function () { apply(kind === 'select'); });
            if (kind !== 'select') {
                input.addEventListener('change', function () { apply(true); });
            }
        }
        if (extra && extra.note) {
            var note = document.createElement('div');
            note.className = 'note';
            note.textContent = extra.note;
            wrap.appendChild(note);
        }
        box.appendChild(wrap);
        return input;
    }

    function modelChoices(empty) {
        return [['', empty]].concat((server.models || []).map(function (m) { return [m, m]; }));
    }

    function renderProps() {
        var box = $('tab-props');
        box.innerHTML = '';
        var info = selId ? find(selId) : null;
        if (!info) {
            box.innerHTML = '<p class="muted">Click a part on the page to change it, or drag new parts from the left.</p>';
            return;
        }
        var n = info.node;
        var h = document.createElement('h4');
        h.textContent = KIND[n.type];
        box.appendChild(h);
        var eb = actionButton('Edit code', function () { showPartCode(n); });
        eb.title = 'Show the code of this part in a window, change it there and press Update code';
        box.appendChild(eb);
        var t = n.type;
        if (FIELD_TYPES.indexOf(t) >= 0) {
            prop(box, 'type', 'Kind of field', 'select', n, {choices: FIELD_TYPES.map(function (x) { return [x, KIND[x]]; }),
                set: function (v) {
                    n.type = v;
                    if (CHOICE.indexOf(v) >= 0 && !(n.options && n.options.length) && !n.source) {
                        n.options = opts3();
                    }
                }});
            prop(box, 'label', 'Label', 'text', n);
            prop(box, 'name', 'Name (sent as)', 'text', n, {note: 'The field name in the request and the table column.'});
            if (CHOICE.indexOf(t) < 0 && t !== 'checkbox' && t !== 'toggle' && t !== 'file' && t !== 'hidden') {
                prop(box, 'placeholder', 'Placeholder', 'text', n);
            }
            if (t === 'select') {
                prop(box, 'placeholder', 'First line (empty choice)', 'text', n, {note: 'Default: Choose...'});
            }
            prop(box, 'default', 'Default value', 'text', n, t === 'checkbox' || t === 'toggle'
                ? {note: 'true to start ticked.'} : null);
            if (t !== 'hidden') {
                prop(box, 'help', 'Help text', 'text', n);
                prop(box, 'required', 'Required', 'check', n);
            }
            if (t === 'number') {
                prop(box, 'min', 'Minimum', 'text', n);
                prop(box, 'max', 'Maximum', 'text', n);
                prop(box, 'step', 'Step', 'text', n, {note: '0.01 for money (a decimal number).'});
            }
            if (['text', 'email', 'password', 'tel', 'url', 'textarea', 'notes'].indexOf(t) >= 0) {
                prop(box, 'maxlength', 'Most characters', 'number', n);
            }
            if (t === 'textarea' || t === 'notes') {
                prop(box, 'rows', 'Lines', 'number', n);
            }
            if (t === 'file') {
                prop(box, 'accept', 'File kinds', 'text', n, {note: 'For example: .pdf,.jpg or image/*'});
                prop(box, 'multiple', 'Several files', 'check', n);
            }
            if (CHOICE.indexOf(t) >= 0) {
                var src = n.source || {};
                prop(box, '_src', 'Options from', 'select', {_src: src.model || ''}, {choices: modelChoices('The list below'),
                    set: function (v) {
                        if (v) {
                            n.source = {model: v, label: src.label || 'name', value: src.value || 'id'};
                        } else {
                            delete n.source;
                        }
                    }});
                if (n.source) {
                    prop(box, 'label', 'Column shown', 'text', n.source, {note: 'The model column people see (name).'});
                    prop(box, 'value', 'Column saved', 'text', n.source, {note: 'Usually id.'});
                } else {
                    prop(box, 'options', 'Options (one a line: value = Label)', 'area', n, {rows: 6,
                        get: function () {
                            return (n.options || []).map(function (o) {
                                return o.value === slug(o.label) ? o.label : o.value + ' = ' + o.label;
                            }).join('\n');
                        },
                        set: function (v) {
                            n.options = v.split('\n').map(function (l) { return l.trim(); }).filter(Boolean).map(function (l) {
                                var m = l.split('=');
                                if (m.length > 1) {
                                    return {value: m[0].trim(), label: m.slice(1).join('=').trim()};
                                }
                                return {value: slug(l), label: l};
                            });
                        }});
                }
            }
            if (t !== 'hidden') {
                prop(box, 'readonly', 'Read only', 'check', n);
            }
            prop(box, 'rules', 'More Laravel rules', 'text', n, {note: 'Separated by |, for example: min:3|alpha_dash'});
        } else if (t === 'repeater') {
            prop(box, 'label', 'Label', 'text', n);
            prop(box, 'name', 'Name (sent as)', 'text', n, {note: 'The list in the request: name[0][field], name[1][field] ...'});
            prop(box, 'min_rows', 'Lines at the start (and the fewest)', 'number', n);
            prop(box, 'max_rows', 'Most lines', 'number', n);
            prop(box, 'required', 'At least the first lines are required', 'check', n);
            prop(box, 'model', 'Line model (its own table)', 'text', n, {note: 'For example InvoiceLine: a table with a key to '
                + 'the page\'s model, and a hasMany relation. Empty: the lines are saved as a list in one column.'});
        } else if (t === 'html') {
            prop(box, 'html', 'Blade code (written as it is)', 'area', n, {rows: 14});
        } else if (t === 'include') {
            prop(box, 'directive', 'Blade line', 'text', n, {note: 'Written as it is, for example @include(\'orders.filters\', [\'open\' => true])',
                set: function (v) {
                    n.directive = v;
                    var m = /@include(?:If)?\s*\(\s*['"]([^'"]+)['"]/.exec(v);
                    if (m) {
                        n.view = m[1];
                    }
                }});
            if (n.open) {
                box.appendChild(actionButton('Close it here', function () { closeHere(n); }));
            } else {
                box.appendChild(actionButton('Edit it here', function () { editHere(n); }));
            }
            box.appendChild(actionButton('Open it alone', function () { openInclude(n.view); }));
            var ip = document.createElement('p');
            ip.className = 'muted';
            ip.style.fontSize = '12px';
            ip.textContent = 'Edit it here keeps this page open: the included file\'s parts become editable in place, and Build '
                + 'page writes both files. Their JavaScript is found in this page\'s scripts too.';
            box.appendChild(ip);
        } else if (t === 'box') {
            prop(box, 'tag', 'Element', 'text', n, {note: 'The page\'s own element (div, section ...), kept with its attributes.'});
            advanced(box, n);
        } else if (t === 'tabnav') {
            var p0 = document.createElement('p');
            p0.className = 'muted';
            p0.textContent = 'The headers of a tabs part, kept where the page has them. Change the tabs (titles, order) on the tabs part.';
            box.appendChild(p0);
        } else if (t === 'form') {
            prop(box, 'success', 'Message after saving', 'text', n, {note: 'Default: Saved.'});
            if ((design.kind || 'page') === 'page') {
                prop(box, 'action', 'Send to (optional)', 'text', n, {note: 'Empty: the page\'s own controller. Or Blade, '
                    + 'such as {{ route(\'customers.update\', $customer) }}'});
                prop(box, 'method', 'Method', 'select', n, {choices: [['', 'POST'], ['PUT', 'PUT'], ['PATCH', 'PATCH'],
                    ['DELETE', 'DELETE']]});
            }
            var p = document.createElement('p');
            p.className = 'muted';
            p.textContent = 'Where the form saves is set in the Page tab.';
            box.appendChild(p);
        } else if (t === 'card' || t === 'tab') {
            prop(box, 'title', 'Title', 'text', n);
            if (t === 'tab') {
                box.appendChild(actionButton('Remove this tab', function () { remove(n.id); }));
            }
        } else if (t === 'col') {
            prop(box, 'span', 'Width (1 to 12)', 'number', n, {note: 'The columns of a row share 12 parts.'});
            box.appendChild(actionButton('Add a column', function () {
                info.list.splice(info.index + 1, 0, prepare({type: 'col', span: n.span || 6, children: []}));
                changed();
            }));
            box.appendChild(actionButton('Remove this column', function () { remove(n.id); }));
        } else if (t === 'row') {
            box.appendChild(actionButton('Add a column', function () {
                kids(n).push(prepare({type: 'col', span: 4, children: []}));
                changed();
            }));
        } else if (t === 'heading') {
            prop(box, 'text', 'Text', 'text', n);
            prop(box, 'level', 'Size', 'select', n, {choices: [['2', 'Large'], ['3', 'Medium'], ['4', 'Small']],
                set: function (v) { n.level = Number(v); }});
        } else if (t === 'paragraph') {
            prop(box, 'text', 'Text', 'area', n);
        } else if (t === 'alert') {
            prop(box, 'text', 'Text', 'area', n, {rows: 3});
            prop(box, 'style', 'Kind', 'select', n, {choices: [['info', 'Information'], ['success', 'Success'],
                ['warning', 'Warning'], ['danger', 'Danger']]});
        } else if (t === 'submit' || t === 'button') {
            prop(box, 'text', 'Text', 'text', n);
            prop(box, 'style', 'Look', 'select', n, {choices: [['primary', 'Main'], ['secondary', 'Normal'],
                ['danger', 'Danger'], ['link', 'Link']]});
            if (t === 'button') {
                prop(box, 'action', 'Does', 'select', n, {choices: [['link', 'Opens an address'], ['button', 'Nothing (for your script)'],
                    ['reset', 'Clears the form']]});
                prop(box, 'href', 'Address', 'text', n, {note: 'A path such as /customers, or a full URL.'});
                prop(box, 'route', 'Or a route name', 'text', n, {note: 'Used instead of the address, e.g. customers.index'});
            }
        } else if (t === 'table') {
            prop(box, 'title', 'Title', 'text', n);
            prop(box, 'model', 'Rows from the model', 'select', n, {choices: modelChoices('(none: fixed rows)')});
            prop(box, 'columns', 'Columns (one a line: column = Label)', 'area', n, {rows: 6,
                get: function () {
                    return (n.columns || []).map(function (c) { return c.field + ' = ' + c.label; }).join('\n');
                },
                set: function (v) {
                    n.columns = v.split('\n').map(function (l) { return l.trim(); }).filter(Boolean).map(function (l) {
                        var m = l.split('=');
                        var f = slug(m[0]);
                        return {field: f, label: m.length > 1 ? m.slice(1).join('=').trim() : f.replace(/_/g, ' ')};
                    });
                }});
            prop(box, 'per_page', 'Rows a page (0 = all)', 'number', n);
        }
        if (FIELD_TYPES.indexOf(t) >= 0 || t === 'form' || t === 'button' || t === 'submit') {
            advanced(box, n);
        }
        var del = actionButton('Remove', function () { remove(n.id); });
        del.style.marginTop = '10px';
        if (t !== 'col' && t !== 'tab') {
            box.appendChild(del);
        }
    }

    /** HTML attributes, the JavaScript connected to the part, and Aire. */
    function advanced(box, n) {
        var t = n.type;
        var attrs = n.attrs || {};
        var h = document.createElement('h4');
        h.textContent = 'JavaScript';
        h.style.marginTop = '14px';
        box.appendChild(h);
        var links = jsLinks(n.id);
        if (!links.length) {
            var none = document.createElement('p');
            none.className = 'muted';
            none.style.fontSize = '12px';
            none.textContent = 'No script is connected to this part (by its id, class, name or an inline handler).';
            box.appendChild(none);
        }
        links.forEach(function (l) {
            var row = document.createElement('div');
            row.className = 'jslink';
            var txt = document.createElement('span');
            txt.innerHTML = '<b>' + esc(l.event) + '</b> \u2192 <code>' + esc(l.handler) + '</code><br><span class="muted">'
                + esc(l.how) + (l.line ? ' \u00b7 ' + esc(l.file) + ':' + l.line : '') + (l.unsaved
                ? ' \u00b7 not built yet' : '') + '</span>';
            row.appendChild(txt);
            var codeBtn = document.createElement('button');
            codeBtn.type = 'button';
            codeBtn.textContent = 'Code';
            codeBtn.title = 'See and change this JavaScript here';
            codeBtn.addEventListener('click', function () {
                if (l.unsaved) {
                    var holder = scriptPartWith(l.handler);
                    if (holder) {
                        showBlade(holder);
                    } else {
                        status('The script is not built yet: Build page writes it, then its code can be shown.', 'err');
                    }
                    return;
                }
                showJs(n, [l]);
            });
            row.appendChild(codeBtn);
            if (l.line) {
                var open = document.createElement('button');
                open.type = 'button';
                open.textContent = 'Open';
                open.title = 'Show it in NetBeans';
                open.addEventListener('click', function () {
                    api('openfile', {file: l.file, line: l.line}).then(function (r) { status(r.message, 'ok'); }).catch(fail);
                });
                row.appendChild(open);
            }
            box.appendChild(row);
        });
        if (links.length > 1) {
            box.appendChild(actionButton('All the JavaScript of this part', function () { showJs(n, links); }));
        }
        newFunctionBox(box, n, links);
        var fns = (lastPreview && lastPreview.js && lastPreview.js.functions) || [];
        var evKey = t === 'form' ? 'onsubmit' : (t === 'button' || t === 'submit') ? 'onclick' : 'onchange';
        var current = (attrs[evKey] || '').replace(/\(.*$/, '').replace(/^return\s+/, '');
        var choices = [['', '(nothing)']].concat(fns.map(function (f) {
            return [f.name, f.name + '()  \u00b7 ' + f.file + (f.line ? ':' + f.line : ' (not built yet)')];
        }));
        if (current && !fns.some(function (f) { return f.name === current; })) {
            choices.push([current, current + '() (not found in the scripts)']);
        }
        prop(box, '_fn', t === 'form' ? 'Runs when sent' : (t === 'button' || t === 'submit') ? 'Runs when clicked'
            : 'Runs when changed', 'select', {_fn: current}, {choices: choices, note: 'Sets ' + evKey + '. The list has the '
            + 'functions of the page\'s scripts.',
            set: function (v) {
                n.attrs = n.attrs || {};
                if (v) {
                    n.attrs[evKey] = t === 'form' ? 'return ' + v + '(event)' : v + '(event)';
                } else {
                    delete n.attrs[evKey];
                }
            }});
        var h2 = document.createElement('h4');
        h2.textContent = 'HTML';
        h2.style.marginTop = '14px';
        box.appendChild(h2);
        var setAttr = function (key) {
            return function (v) {
                n.attrs = n.attrs || {};
                if (v) {
                    n.attrs[key] = v;
                } else {
                    delete n.attrs[key];
                }
            };
        };
        prop(box, '_id', 'id', 'text', {_id: attrs.id || ''}, {set: setAttr('id'), note: FIELD_TYPES.indexOf(t) >= 0
            ? 'Empty: the field\'s name.' : 'Scripts can find the part by it.'});
        prop(box, '_class', 'CSS classes', 'text', {_class: attrs['class'] || ''}, {set: setAttr('class'),
            note: 'Empty: the classes of the page\'s CSS framework.'});
        prop(box, '_more', 'More attributes (one a line: name=value)', 'area', n, {rows: 3,
            get: function () {
                return Object.keys(attrs).filter(function (k) { return k !== 'id' && k !== 'class'; }).map(function (k) {
                    return k + '=' + attrs[k];
                }).join('\n');
            },
            set: function (v) {
                var keep = {};
                if (attrs.id) {
                    keep.id = attrs.id;
                }
                if (attrs['class']) {
                    keep['class'] = attrs['class'];
                }
                v.split('\n').forEach(function (line) {
                    var at = line.indexOf('=');
                    var k = (at < 0 ? line : line.slice(0, at)).trim();
                    if (k) {
                        keep[k] = at < 0 ? '' : line.slice(at + 1).trim();
                    }
                });
                n.attrs = keep;
            }});
        if (server.aire || design.aire) {
            prop(box, 'aire', 'Written as', 'select', {aire: n.aire || ''}, {choices: [['', 'HTML'], ['facade',
                'Aire ({{ Aire::... }})'], ['component', 'Aire component (<x-aire::...>)']],
                set: function (v) {
                    if (v) {
                        n.aire = v;
                    } else {
                        delete n.aire;
                    }
                }});
        }
    }

    // ------------------------------------------------------------ a new function for an event

    var EVENTS = {
        button: ['click', 'dblclick', 'mouseenter', 'mouseleave', 'focus', 'blur', 'keydown'],
        form: ['submit', 'reset', 'input', 'change'],
        typing: ['input', 'change', 'keyup', 'keydown', 'focus', 'blur', 'click'],
        picking: ['change', 'click', 'focus', 'blur']
    };
    var PICKING = ['select', 'multiselect', 'checkbox', 'toggle', 'checkboxes', 'radio', 'file', 'color', 'date', 'time',
        'datetime'];
    var EVENT_TEXT = {click: 'click (clicked)', dblclick: 'dblclick (double-clicked)', mouseenter: 'mouseenter (mouse over it)',
        mouseleave: 'mouseleave (mouse leaves)', focus: 'focus (gets the focus)', blur: 'blur (loses the focus)',
        keydown: 'keydown (a key pressed)', keyup: 'keyup (a key released)', input: 'input (typed in)',
        change: 'change (changed)', submit: 'submit (sent)', reset: 'reset (cleared)'};

    function partEvents(t) {
        if (t === 'button' || t === 'submit') {
            return EVENTS.button;
        }
        if (t === 'form') {
            return EVENTS.form;
        }
        if (t === 'hidden' || FIELD_TYPES.indexOf(t) < 0) {
            return [];
        }
        return PICKING.indexOf(t) >= 0 ? EVENTS.picking : EVENTS.typing;
    }

    /** The part is repeated (line items): one id for many rows, so no function is tied to it here. */
    function inRepeater(n) {
        var hit = false;
        walk(design, function (x) {
            if (x.type === 'repeater' && contains(x, n.id)) {
                hit = true;
                return false;
            }
        });
        return hit;
    }

    /** Every HTML id the page's parts have (fields: their name). */
    function usedIds(except) {
        var ids = {};
        walk(design, function (x) {
            if (x === except) {
                return;
            }
            if (x.attrs && x.attrs.id) {
                ids[x.attrs.id] = true;
            }
            if (FIELD_TYPES.indexOf(x.type) >= 0 && x.name) {
                ids[x.name] = true;
            }
        });
        return ids;
    }

    /** The id the part has in the page, or '' when it has none (buttons and forms get one only when asked). */
    function partHtmlId(n) {
        if (n.attrs && n.attrs.id) {
            return n.attrs.id;
        }
        return FIELD_TYPES.indexOf(n.type) >= 0 ? (n.name || '') : '';
    }

    function newHtmlId(n) {
        var base = slug(n.type === 'form' ? (n.title || design.title || 'main') + ' form'
            : (n.text || n.label || n.type) + ' button', '-') || 'part';
        if (/^[0-9]/.test(base)) {
            base = 'p-' + base;
        }
        var ids = usedIds(n);
        var id = base;
        for (var k = 2; ids[id]; k++) {
            id = base + '-' + k;
        }
        return id;
    }

    /** Where the last page script (no src, JavaScript) of a Blade text ends: the index of its </script>, or -1. */
    function scriptEnd(html) {
        var re = /<script\b([^>]*)>([\s\S]*?)<\/script>/gi;
        var m;
        var at = -1;
        while ((m = re.exec(html || '')) !== null) {
            var tag = m[1];
            var type = /\btype\s*=\s*["']?([^"'\s>]+)/i.exec(tag);
            if (/\bsrc\s*=/i.test(tag) || type && !/^(text\/javascript|application\/javascript|module)$/i.test(type[1])) {
                continue;
            }
            at = m.index + m[0].length - '</script>'.length;
        }
        return at;
    }

    /** The code added at the end of the script that ends at {@code at}, with the script's own indent. */
    function addToScript(html, at, code) {
        var open = html.toLowerCase().lastIndexOf('<script', at);
        var inside = html.slice(html.indexOf('>', open) + 1, at);
        var ind = /\n([ \t]*)\S/.exec(inside);
        var pad = ind ? ind[1] : '';
        var closePad = /([ \t]*)$/.exec(html.slice(0, at))[1];
        var body = code.replace(/\s+$/, '').split('\n').map(function (l) { return l ? pad + l : l; }).join('\n');
        return html.slice(0, at).replace(/\s*$/, '') + '\n\n' + body + '\n' + closePad + html.slice(at);
    }

    /**
     * The Blade text that holds a page script with this text: a Blade code part, or the page's frame (what is
     * around its content, such as @push('scripts')), as a part-like object the Blade window can change.
     */
    function scriptPartWith(text) {
        var out = null;
        walk(design, function (x) {
            if (x.type === 'html' && x.html && x.html.indexOf(text) >= 0 && /<script\b/i.test(x.html)) {
                out = x;
            }
        });
        if (!out && design.frame) {
            ['before', 'after'].forEach(function (k) {
                var h = design.frame[k] || '';
                if (!out && h.indexOf(text) >= 0 && /<script\b/i.test(h)) {
                    out = {type: 'html', html: h, frame: k};
                }
            });
        }
        return out;
    }

    /**
     * Adds the code to the page's last script: around the content (@push('scripts') ...), else in a Blade code
     * part, else in a new script at the end of the page.
     */
    function addPageScript(code) {
        var f = design.frame;
        if (f) {
            var keys = ['after', 'before'];
            for (var i = 0; i < keys.length; i++) {
                var at0 = scriptEnd(f[keys[i]]);
                if (at0 >= 0) {
                    f[keys[i]] = addToScript(f[keys[i]], at0, code);
                    return 'Added the function at the end of the page\'s script.';
                }
            }
        }
        var holder = null;
        walk(design, function (x) {
            if (x.type === 'html' && x.html && scriptEnd(x.html) >= 0
                    && /<\/script>\s*(?:@endpush|@endprepend|@endsection|@stop|@show)?\s*$/i.test(x.html)) {
                holder = x;
            }
        });
        if (holder) {
            holder.html = addToScript(holder.html, scriptEnd(holder.html), code);
            return 'Added the function at the end of the page\'s script.';
        }
        var part = {type: 'html', html: '<script>\n' + code.replace(/\s+$/, '') + '\n</script>'};
        part.id = newId();
        kids(design).push(part);
        return 'Added the function in a new script at the end of the page.';
    }

    /** Under the part's JavaScript: a function for an event, made and shown in the code window. */
    function newFunctionBox(box, n, links) {
        var events = partEvents(n.type);
        if (!events.length) {
            return;
        }
        var wrap = document.createElement('div');
        wrap.className = 'newfn';
        if (inRepeater(n)) {
            var rep = document.createElement('p');
            rep.className = 'muted';
            rep.style.fontSize = '12px';
            rep.textContent = 'A part of the line items repeats on every row, so a function is not tied to its id here.';
            box.appendChild(rep);
            return;
        }
        var has = {};
        links.forEach(function (l) { has[l.event] = true; });
        var first = events.filter(function (e) { return !has[e]; })[0] || events[0];
        var title = document.createElement('div');
        title.className = 'newfn-title';
        title.textContent = links.length ? 'Another event' : 'Make a function for an event';
        wrap.appendChild(title);
        var evSel = document.createElement('select');
        evSel.className = 'newfn-event';
        events.forEach(function (e) {
            var o = document.createElement('option');
            o.value = e;
            o.textContent = (EVENT_TEXT[e] || e) + (has[e] ? ' \u00b7 has one' : '');
            evSel.appendChild(o);
        });
        evSel.value = first;
        var lbl = document.createElement('label');
        lbl.textContent = 'Event';
        lbl.appendChild(evSel);
        wrap.appendChild(lbl);
        var whereSel = document.createElement('select');
        whereSel.className = 'newfn-where';
        var files = (lastPreview && lastPreview.js && lastPreview.js.files) || [];
        [['', 'This page\'s script']].concat(files.map(function (f) { return [f, f]; }))
            .forEach(function (c) {
                var o = document.createElement('option');
                o.value = c[0];
                o.textContent = c[1];
                whereSel.appendChild(o);
            });
        var wl = document.createElement('label');
        wl.textContent = 'Put it in';
        wl.appendChild(whereSel);
        wrap.appendChild(wl);
        var id = partHtmlId(n);
        var group = (n.type === 'radio' || n.type === 'checkboxes') && n.name;
        var go = actionButton('Make the function', function () {
            showNewFunction(n, evSel.value, whereSel.value);
        });
        go.className = 'newfn-go';
        wrap.appendChild(go);
        var note = document.createElement('div');
        note.className = 'note muted';
        note.style.fontSize = '11px';
        note.textContent = 'The function is tied to ' + (group ? 'the part by its name ' + n.name : id ? 'the part\'s id #' + id
            : 'the part by a new id (#' + newHtmlId(n) + ')') + ' and shown in the code window first: Update code adds it, '
            + 'Cancel leaves everything as it was.';
        wrap.appendChild(note);
        box.appendChild(wrap);
    }

    /** The new function in the code window: Update code puts it in the page's script or the chosen file. */
    function showNewFunction(n, event, file) {
        var token = ++jsToken;
        jsPart = n;
        jsSections = [];
        var id = partHtmlId(n);
        var newIdFor = '';
        if (!id && !((n.type === 'radio' || n.type === 'checkboxes') && n.name)) {
            newIdFor = newHtmlId(n);
            id = newIdFor;
        }
        var body = $('jsBody');
        body.innerHTML = '<p class="muted">Making the function ...</p>';
        $('jsTitle').textContent = 'New function for ' + (KIND[n.type] || n.type) + (n.label ? ' \u201c' + n.label + '\u201d'
            : n.text ? ' \u201c' + n.text + '\u201d' : '');
        $('jsSub').textContent = event + ' \u2192 ' + (file || 'this page\'s script');
        $('jsInfo').textContent = '';
        $('jsUpdate').disabled = true;
        $('jsOpen').hidden = true;
        $('jsModal').hidden = false;
        var part = {type: n.type, name: n.name || '', label: n.label || '', text: n.text || '', title: n.title || ''};
        var taken = jsFunctions().map(function (f) { return f.name; });
        api('jsevent', {part: part, partId: id, event: event, taken: taken}).then(function (r) {
            if (token !== jsToken) {
                return;
            }
            body.innerHTML = '';
            var sec = document.createElement('div');
            sec.className = 'jssec';
            var h = document.createElement('h5');
            h.textContent = 'function ' + r['function'] + ' \u00b7 ' + (file ? 'added at the end of ' + file
                : 'added to the page\'s script');
            sec.appendChild(h);
            var ed = codeEditor(r.code.replace(/\s+$/, ''), 1);
            ed.classList.add('newcode');
            sec.appendChild(ed);
            var note = document.createElement('div');
            note.className = 'note muted';
            note.style.fontSize = '11px';
            note.textContent = (newIdFor ? 'The part gets the id ' + newIdFor + ' (Build page or Live writes it). ' : '')
                + (file ? 'Update code adds the code to ' + file + ' now.' : 'Update code adds it to the page (Undo takes it '
                + 'back); Build page or Live writes it into the file.');
            sec.appendChild(note);
            body.appendChild(sec);
            var ta = ed.querySelector('textarea');
            jsSections.push({kind: 'new', textarea: ta, value: ta.value, file: file, newId: newIdFor, fn: r['function']});
            $('jsUpdate').disabled = false;
            ta.focus();
            var at = ta.value.indexOf('// Your code here.');
            if (at >= 0) {
                ta.setSelectionRange(at, at + '// Your code here.'.length);
            }
        }, function (e) {
            if (token === jsToken) {
                body.innerHTML = '';
                var er = document.createElement('p');
                er.className = 'muted';
                er.textContent = e.message;
                body.appendChild(er);
            }
        });
    }

    // ------------------------------------------------------------ the JavaScript window

    var jsSections = [];
    var jsPart = null;
    var jsToken = 0;

    function jsFunctions() {
        return (lastPreview && lastPreview.js && lastPreview.js.functions) || [];
    }

    /** The code of the links: the listener where it is, the function it calls, inline attributes. */
    function showJs(n, links) {
        var token = ++jsToken;
        jsPart = n;
        jsSections = [];
        var body = $('jsBody');
        body.innerHTML = '<p class="muted">Reading the code ...</p>';
        $('jsTitle').textContent = 'JavaScript of ' + (KIND[n.type] || n.type) + (n.text ? ' \u201c' + n.text + '\u201d' : n.name
            ? ' ' + n.name : '');
        $('jsSub').textContent = links.map(function (l) { return l.event + ' \u2192 ' + l.handler; }).join(' \u00b7 ');
        $('jsInfo').textContent = '';
        $('jsUpdate').disabled = true;
        $('jsOpen').hidden = false;
        $('jsModal').hidden = false;
        var jobs = [];
        var seen = {};
        var fns = jsFunctions();
        var addFunction = function (name) {
            fns.filter(function (f) { return f.name === name; }).forEach(function (f) {
                var key = f.file + ':' + f.line;
                if (!seen[key]) {
                    seen[key] = true;
                    jobs.push({kind: 'function', title: 'function ' + name, file: f.file, line: f.line});
                }
            });
        };
        links.forEach(function (l) {
            if (l.how.indexOf('inline ') === 0) {
                jobs.push({kind: 'attr', title: l.how.slice(7) + ' (on the part)', attr: l.how.slice(7), value: l.handler});
                var re = /([A-Za-z_$][\w$]*)\s*\(/g;
                var m;
                while ((m = re.exec(l.handler)) !== null) {
                    addFunction(m[1]);
                }
            } else if (l.line) {
                var key = l.file + ':' + l.line;
                if (!seen[key]) {
                    seen[key] = true;
                    jobs.push({kind: 'code', title: l.event + ' \u2192 ' + l.handler + ' (' + l.how + ')', file: l.file, line: l.line});
                }
                if (/^[A-Za-z_$][\w$.]*$/.test(l.handler)) {
                    addFunction(l.handler.replace(/^window\./, ''));
                }
            }
        });
        Promise.all(jobs.map(function (j) {
            if (j.kind === 'attr') {
                return Promise.resolve(j);
            }
            return api('jscode', {file: j.file, line: j.line}).then(function (r) {
                j.code = r;
                return j;
            }, function (e) {
                j.error = e.message;
                return j;
            });
        })).then(function (all) {
            if (token !== jsToken) {
                return; // a newer window was asked for
            }
            body.innerHTML = '';
            if (!all.length) {
                body.innerHTML = '<p class="muted">No code to show.</p>';
            }
            all.forEach(function (j) { body.appendChild(jsSection(j)); });
            var first = body.querySelector('textarea, input.jsattr');
            if (first) {
                first.focus();
            }
        });
    }

    function ctx(text, firstLine) {
        var pre = document.createElement('pre');
        pre.className = 'jsctx';
        var lines = text.replace(/\n$/, '').split('\n');
        pre.innerHTML = lines.map(function (l, k) {
            return '<span class="ln">' + (firstLine + k) + '</span>' + esc(l);
        }).join('\n');
        return pre;
    }

    function jsSection(j) {
        var sec = document.createElement('div');
        sec.className = 'jssec';
        var h = document.createElement('h5');
        h.textContent = j.title + (j.code ? ' \u00b7 ' + j.code.file + ':' + j.code.startLine + (j.code.endLine > j.code.startLine
            ? '-' + j.code.endLine : '') : '');
        sec.appendChild(h);
        if (j.error) {
            var er = document.createElement('p');
            er.className = 'muted';
            er.textContent = j.error;
            sec.appendChild(er);
            return sec;
        }
        if (j.kind === 'attr') {
            var input = document.createElement('input');
            input.className = 'jsattr';
            input.value = j.value;
            input.addEventListener('input', jsDirty);
            j.input = input;
            jsSections.push(j);
            sec.appendChild(input);
            var note = document.createElement('div');
            note.className = 'note muted';
            note.style.fontSize = '11px';
            note.textContent = 'The ' + j.attr + ' attribute of the part: Update code changes it here (Build page or Live writes it).';
            sec.appendChild(note);
            return sec;
        }
        var c = j.code;
        if (c.before && c.before.trim()) {
            sec.appendChild(ctx(c.before.replace(/[^\n]*$/, ''), c.beforeLine));
        }
        var ed = codeEditor(c.code, c.startLine);
        sec.appendChild(ed);
        if (c.after && c.after.trim()) {
            var afterText = c.after;
            sec.appendChild(ctx(afterText.replace(/^\n/, ''), c.endLine + (afterText.indexOf('\n') === 0 ? 1 : 0)));
        }
        j.textarea = ed.querySelector('textarea');
        jsSections.push(j);
        return sec;
    }

    /** A code box with line numbers that starts at startLine; it is marked when its text is not the code any more. */
    function codeEditor(code, startLine) {
        var ed = document.createElement('div');
        ed.className = 'jsedit';
        var gutter = document.createElement('div');
        gutter.className = 'jsgutter';
        var ta = document.createElement('textarea');
        ta.spellcheck = false;
        ta.value = code;
        ta.rows = Math.min(28, Math.max(4, code.split('\n').length + 1));
        var lines = function () {
            var count = ta.value.split('\n').length;
            var out = [];
            for (var k = 0; k < count; k++) {
                out.push(startLine + k);
            }
            gutter.textContent = out.join('\n');
        };
        lines();
        ta.addEventListener('input', function () {
            lines();
            ed.classList.toggle('changed', ta.value !== code);
            jsDirty();
        });
        ta.addEventListener('scroll', function () { gutter.scrollTop = ta.scrollTop; });
        ta.addEventListener('keydown', function (e) {
            if (e.key === 'Tab') {
                e.preventDefault();
                var s0 = ta.selectionStart;
                ta.setRangeText('    ', s0, ta.selectionEnd, 'end');
                ta.dispatchEvent(new Event('input'));
            }
        });
        ed.appendChild(gutter);
        ed.appendChild(ta);
        return ed;
    }

    /**
     * Where a Blade code part is written in the files the page makes: the file, its first line and a few lines
     * around it (null when it is not found, for example before the first preview).
     */
    function bladePlace(code) {
        var mine = code.replace(/\r/g, '').replace(/\s+$/, '').split('\n');
        var first = 0;
        while (first < mine.length && !mine[first].trim()) {
            first++;
        }
        if (first >= mine.length) {
            return null;
        }
        var files = ((lastPreview && lastPreview.files) || []).filter(function (f) { return /\.blade\.php$/.test(f.path); });
        for (var i = 0; i < files.length; i++) {
            var lines = files[i].text.replace(/\r/g, '').split('\n');
            for (var k = 0; k < lines.length; k++) {
                if (lines[k].trim() !== mine[first].trim()) {
                    continue;
                }
                var ok = true;
                for (var m = first + 1; m < mine.length && ok; m++) {
                    ok = k + m - first < lines.length && lines[k + m - first].trim() === mine[m].trim();
                }
                if (!ok) {
                    continue;
                }
                var start = k - first;
                var end = start + mine.length;
                while (end > start && !(mine[end - start - 1] || '').trim()) {
                    end--;
                }
                var from = Math.max(0, start - 6);
                return {file: files[i].path, line: start + 1, before: lines.slice(from, Math.max(0, start)).join('\n'),
                    beforeLine: from + 1, after: lines.slice(end, end + 6).join('\n'), afterLine: end + 1};
            }
        }
        return null;
    }

    /** The code of a Blade code part in the same window: Cancel leaves it, Update code puts it in the design. */
    function showBlade(n) {
        ++jsToken;
        jsPart = n;
        jsSections = [];
        var code = n.html || '';
        var place = bladePlace(code);
        $('jsTitle').textContent = n.frame ? 'Blade code around the page\'s content' : 'Blade code';
        $('jsSub').textContent = place ? 'Written in ' + place.file + ' from line ' + place.line
            + ' (the lines around it are as the page writes them)' : 'Written as it is where the part is on the page';
        $('jsInfo').textContent = '';
        $('jsUpdate').disabled = true;
        var body = $('jsBody');
        body.innerHTML = '';
        var sec = document.createElement('div');
        sec.className = 'jssec';
        if (place && place.before.trim()) {
            sec.appendChild(ctx(place.before, place.beforeLine));
        }
        var ed = codeEditor(code, place ? place.line : 1);
        sec.appendChild(ed);
        if (place && place.after.trim()) {
            sec.appendChild(ctx(place.after, place.afterLine));
        }
        var note = document.createElement('div');
        note.className = 'note muted';
        note.style.fontSize = '11px';
        note.textContent = 'Update code changes the part (Undo takes it back); Build page or Live writes it into the file.';
        sec.appendChild(note);
        body.appendChild(sec);
        jsSections.push({kind: 'blade', textarea: ed.querySelector('textarea'), value: code});
        $('jsOpen').hidden = true;
        $('jsModal').hidden = false;
        ed.querySelector('textarea').focus();
    }

    /** The code of any part in the window: what the builder writes for it, read back into the part on Update code. */
    function showPartCode(n) {
        if (n.type === 'html') {
            showBlade(n);
            return;
        }
        if (n.type === 'include' && !n.open) {
            showIncludeFile(n);
            return;
        }
        var token = ++jsToken;
        jsPart = n;
        jsSections = [];
        var body = $('jsBody');
        body.innerHTML = '<p class="muted">Reading the code ...</p>';
        $('jsTitle').textContent = 'Code of ' + (KIND[n.type] || n.type) + (n.label ? ' \u201c' + n.label + '\u201d' : n.text
            ? ' \u201c' + n.text + '\u201d' : n.title ? ' \u201c' + n.title + '\u201d' : '');
        $('jsSub').textContent = '';
        $('jsInfo').textContent = '';
        $('jsUpdate').disabled = true;
        $('jsOpen').hidden = true;
        $('jsModal').hidden = false;
        api('partcode', {design: design, id: n.id, css: $('cssSel').value}).then(function (r) {
            if (token !== jsToken) {
                return;
            }
            r.code = r.code.replace(/\s+$/, '');
            var place = bladePlace(r.code);
            $('jsSub').textContent = [r.what, place ? 'Written in ' + place.file + ' from line ' + place.line : '']
                .filter(Boolean).join(' \u00b7 ');
            body.innerHTML = '';
            var sec = document.createElement('div');
            sec.className = 'jssec';
            if (place && place.before.trim()) {
                sec.appendChild(ctx(place.before, place.beforeLine));
            }
            var ed = codeEditor(r.code, place ? place.line : 1);
            sec.appendChild(ed);
            if (place && place.after.trim()) {
                sec.appendChild(ctx(place.after, place.afterLine));
            }
            var note = document.createElement('div');
            note.className = 'note muted';
            note.style.fontSize = '11px';
            note.textContent = 'Update code reads the code back into the page (Undo takes it back); settings the code does not '
                + 'show, like extra rules, are kept. Build page or Live writes it into the file.';
            sec.appendChild(note);
            body.appendChild(sec);
            jsSections.push({kind: 'part', textarea: ed.querySelector('textarea'), value: r.code, id: n.id});
            ed.querySelector('textarea').focus();
        }, function (e) {
            if (token === jsToken) {
                body.innerHTML = '';
                var er = document.createElement('p');
                er.className = 'muted';
                er.textContent = e.message;
                body.appendChild(er);
            }
        });
    }

    /** An include that is not opened here: its Blade line and its own file, which Update code writes. */
    function showIncludeFile(n) {
        var token = ++jsToken;
        jsPart = n;
        jsSections = [];
        var body = $('jsBody');
        body.innerHTML = '<p class="muted">Reading the file ...</p>';
        $('jsTitle').textContent = 'Code of the include ' + (n.view || '');
        $('jsSub').textContent = '';
        $('jsInfo').textContent = '';
        $('jsUpdate').disabled = true;
        $('jsOpen').hidden = false;
        $('jsModal').hidden = false;
        api('filecode', {view: n.view || ''}).then(function (r) {
            if (token !== jsToken) {
                return;
            }
            body.innerHTML = '';
            var line = {kind: 'directive', title: 'The Blade line (on the page)', value: n.directive || '@include(\'' + n.view + '\')'};
            var sec = document.createElement('div');
            sec.className = 'jssec';
            var h = document.createElement('h5');
            h.textContent = line.title;
            sec.appendChild(h);
            var input = document.createElement('input');
            input.className = 'jsattr';
            input.value = line.value;
            input.addEventListener('input', jsDirty);
            line.input = input;
            sec.appendChild(input);
            body.appendChild(sec);
            jsSections.push(line);
            var text = r.text.replace(/\r\n/g, '\n');
            var lines = text.split('\n').length;
            body.appendChild(jsSection({kind: 'code', title: 'The included file', code: {file: r.file, start: 0,
                end: r.text.length, original: r.text, code: text, startLine: 1, endLine: lines, before: '', after: ''}}));
            $('jsSub').textContent = r.file + ' \u00b7 Update code writes the file now';
            input.focus();
        }, function (e) {
            if (token === jsToken) {
                body.innerHTML = '';
                var er = document.createElement('p');
                er.className = 'muted';
                er.textContent = e.message;
                body.appendChild(er);
            }
        });
    }

    function jsChanged() {
        return jsSections.filter(function (j) {
            return j.kind === 'attr' || j.kind === 'directive' ? j.input.value !== j.value
                : j.kind === 'blade' || j.kind === 'part' || j.kind === 'new' ? j.textarea.value !== j.value
                : j.textarea.value !== j.code.code;
        });
    }

    /** What Update code writes: the changed code, and a new function even when it was not changed. */
    function jsPending() {
        var out = jsChanged();
        jsSections.forEach(function (j) {
            if (j.kind === 'new' && out.indexOf(j) < 0 && j.textarea.value.trim()) {
                out.push(j);
            }
        });
        return out;
    }

    function jsDirty() {
        var n = jsChanged().length;
        $('jsUpdate').disabled = jsPending().length === 0;
        $('jsInfo').textContent = n ? n + ' changed' : '';
    }

    function closeJs(force) {
        if (!force && jsChanged().length && !window.confirm('Close without updating the changed code?')) {
            return;
        }
        $('jsModal').hidden = true;
        jsSections = [];
    }

    /** Writes each changed piece of code into its file, one after the other (the files are checked first). */
    function updateJs() {
        var changed = jsPending();
        if (!changed.length) {
            return;
        }
        $('jsUpdate').disabled = true;
        $('jsInfo').textContent = 'Updating ...';
        var msgs = [];
        var attrs = false;
        changed.reduce(function (p, j) {
            return p.then(function () {
                if (j.kind === 'part') {
                    return api('partset', {design: design, id: j.id, code: j.textarea.value, css: $('cssSel').value})
                        .then(function (r) {
                            design = r.design;
                            attrs = true;
                            msgs.push(r.message);
                        });
                }
                if (j.kind === 'directive') {
                    var v = j.input.value.trim();
                    jsPart.directive = v;
                    var vm = /@include(?:If)?\s*\(\s*['"]([^'"]+)['"]/.exec(v);
                    if (vm) {
                        jsPart.view = vm[1];
                    }
                    attrs = true;
                    msgs.push('Changed the Blade line of the include.');
                    return null;
                }
                if (j.kind === 'new') {
                    var code = j.textarea.value.replace(/\r\n/g, '\n');
                    var giveId = function () {
                        if (j.newId) {
                            jsPart.attrs = jsPart.attrs || {};
                            jsPart.attrs.id = j.newId;
                            attrs = true;
                            msgs.push('The part has the id ' + j.newId + ' now.');
                        }
                    };
                    if (j.file) {
                        return api('jsappend', {file: j.file, code: code}).then(function (r) {
                            msgs.push(r.message);
                            giveId();
                        });
                    }
                    msgs.push(addPageScript(code));
                    giveId();
                    attrs = true;
                    return null;
                }
                if (j.kind === 'blade' && jsPart.frame && design.frame) {
                    design.frame[jsPart.frame] = j.textarea.value;
                    attrs = true;
                    msgs.push('Changed the script of the page.');
                    return null;
                }
                if (j.kind === 'blade') {
                    jsPart.html = j.textarea.value;
                    attrs = true;
                    msgs.push('Changed the Blade code of the part.');
                    return null;
                }
                if (j.kind === 'attr') {
                    jsPart.attrs = jsPart.attrs || {};
                    jsPart.attrs[j.attr] = j.input.value;
                    attrs = true;
                    msgs.push('Changed ' + j.attr + ' of the part.');
                    return null;
                }
                return api('jssave', {file: j.code.file, start: j.code.start, end: j.code.end, original: j.code.original,
                    code: j.textarea.value}).then(function (r) { msgs.push(r.message); });
            });
        }, Promise.resolve()).then(function () {
            closeJs(true);
            if (attrs) {
                changedDesign();
            } else {
                schedulePreview();
            }
            status(msgs.join(' '), 'ok');
        }).catch(function (e) {
            $('jsInfo').textContent = '';
            $('jsUpdate').disabled = false;
            fail(e);
        });
    }

    function changedDesign() {
        changed();
    }

    function actionButton(text, fn) {
        var b = document.createElement('button');
        b.type = 'button';
        b.textContent = text;
        b.style.marginRight = '6px';
        b.addEventListener('click', fn);
        return b;
    }

    // ------------------------------------------------------------ the Page tab

    function renderPage() {
        var box = $('tab-page');
        box.innerHTML = '';
        var h = document.createElement('h4');
        h.textContent = 'The page';
        box.appendChild(h);
        var kind = design.kind || 'page';
        if (design.source_view) {
            var src = document.createElement('div');
            src.className = 'warnings';
            src.textContent = 'Read from ' + design.source_view + '. Build page writes only this view (after the review); its '
                + 'layout and other sections stay as they are. Parts shown as Blade code are kept word for word.';
            box.appendChild(src);
        }
        prop(box, 'kind', 'Kind', 'select', design, {choices: [['page', 'A page with forms'], ['module',
            'A module: list, add, show, change, delete'], ['modal', 'A modal (a component for any page)'],
            ['api', 'A JSON API (no pages)']],
            set: function (v) {
                design.kind = v;
                if (v !== 'page') {
                    delete design.only_view;
                }
            }});
        prop(box, 'title', kind === 'module' ? 'Title of the list' : 'Title', 'text', design);
        prop(box, 'name', 'Design name', 'text', design, {note: 'Saved as resources/builder/NAME.json; routes are named after it.',
            set: function (v) { design.name = slug(v, '-'); }});
        prop(box, 'view', kind === 'module' ? 'Views folder' : 'Blade view', 'text', design, {note: kind === 'module'
            ? 'customers = resources/views/customers/index, create, edit, show' : kind === 'modal'
            ? 'components.customer-form = <x-customer-form />' : 'folder.page = resources/views/folder/page.blade.php'});
        if (!design.only_view) {
            prop(box, 'route', kind === 'module' ? 'Address of the list (URL)' : kind === 'modal' ? 'Address the form '
                + 'sends to' : 'Address (URL)', 'text', design);
            prop(box, 'controller', 'Controller', 'text', design);
        }
        if (design.source_view) {
            prop(box, 'only_view', 'Only the view (no controller or routes)', 'check', design);
        }
        if (kind !== 'api' && !design.only_view) {
            prop(box, 'stack', 'Made with', 'select', design, {choices: [['blade', 'Blade and a controller'],
                ['livewire', 'Livewire (live, no page reloads)']], note: server.livewire ? 'This project has Livewire '
                + server.livewire + '.' : 'Livewire is not installed yet: composer require livewire/livewire.'});
        }
        if (kind === 'modal') {
            prop(box, 'trigger', 'Button text', 'text', design, {note: 'The button that opens the modal.'});
        }
        if ((server.aire || design.aire) && kind !== 'api' && design.stack !== 'livewire') {
            prop(box, 'aire', 'New form parts are written as', 'select', {aire: design.aire || ''}, {choices: [['', 'HTML'],
                ['facade', 'Laravel Aire ({{ Aire::input(...) }})'], ['component', 'Laravel Aire components (<x-aire::input />)']],
                note: server.aire ? 'This project has Laravel Aire.' : 'glhd/aire is not in composer.json yet.',
                set: function (v) {
                    if (v) {
                        design.aire = v;
                    } else {
                        delete design.aire;
                    }
                }});
        }
        if (kind === 'module') {
            prop(box, 'api', 'Also a JSON API (routes/api.php and an OpenAPI file)', 'check', design);
        }
        if (kind === 'module') {
            listSettings(box);
        }
        var h2 = document.createElement('h4');
        h2.textContent = 'What the form does with the data';
        box.appendChild(h2);
        prop(box, 'save', 'Saving', 'select', design, {choices: [['none', 'Checks it; you add the saving code'],
            ['model', 'Saves with an existing model'], ['new', 'Saves in a new table (migration and model)']]});
        if (design.save === 'model') {
            prop(box, 'model', 'Model', 'select', design, {choices: modelChoices('Choose a model')});
        } else if (design.save === 'new') {
            prop(box, 'model', 'New model', 'text', design, {note: 'For example Customer.'});
            prop(box, 'table', 'New table', 'text', design, {note: 'Empty: from the model (customers).'});
        }
        var hasInc = false;
        walk(design, function (x) {
            if (x.type === 'include') {
                hasInc = true;
                return false;
            }
        });
        if (hasInc) {
            var ib = actionButton('Edit all included files here', editAllHere);
            ib.style.marginTop = '10px';
            box.appendChild(ib);
        }
        var info = document.createElement('div');
        info.className = 'muted';
        info.style.fontSize = '12px';
        info.style.marginTop = '12px';
        info.textContent = 'Project: ' + (server.project || '') + ' \u00b7 Laravel ' + (server.laravel || '?') + ' \u00b7 '
            + (server.css || 'plain') + ' \u00b7 layout ' + (server.layout || 'none')
            + (server.ai ? ' \u00b7 AI: ' + (server.aiName || 'on') : ' \u00b7 AI is off');
        box.appendChild(info);
    }

    /** A module's list page: columns, search, filters, pages, order. */
    function listSettings(box) {
        var l = design.list || (design.list = {});
        var h = document.createElement('h4');
        h.textContent = 'The list page';
        box.appendChild(h);
        var fields = [];
        var form = null;
        walk(design, function (n) {
            if (n.type === 'form') {
                form = n;
                return false;
            }
        });
        walk(form || design, function (n, list, k, parent) {
            if ((FIELD_TYPES.indexOf(n.type) >= 0 || n.type === 'repeater') && parent.type !== 'repeater') {
                fields.push(n);
            }
        });
        var checks = function (key, title, filter, note) {
            var wrap = document.createElement('div');
            wrap.className = 'prop';
            var lab = document.createElement('label');
            lab.textContent = title;
            wrap.appendChild(lab);
            var c = document.createElement('div');
            c.className = 'checks';
            var chosen = l[key] || [];
            fields.filter(filter).forEach(function (f) {
                var x = document.createElement('label');
                var i = document.createElement('input');
                i.type = 'checkbox';
                i.checked = chosen.indexOf(f.name) >= 0;
                i.addEventListener('change', function () {
                    var now = (l[key] || []).filter(function (v) { return v !== f.name; });
                    if (i.checked) {
                        now.push(f.name);
                    }
                    l[key] = now;
                    changed();
                });
                x.appendChild(i);
                x.appendChild(document.createTextNode(f.label || f.name));
                c.appendChild(x);
            });
            wrap.appendChild(c);
            if (note) {
                var nt = document.createElement('div');
                nt.className = 'note';
                nt.textContent = note;
                wrap.appendChild(nt);
            }
            box.appendChild(wrap);
        };
        checks('columns', 'Columns', function (f) { return ['password', 'repeater', 'hidden'].indexOf(f.type) < 0; });
        checks('search', 'Search in', function (f) { return ['text', 'email', 'tel', 'url', 'textarea', 'notes'].indexOf(f.type) >= 0; },
            'One search box looks in these columns.');
        checks('filters', 'Filters', function (f) { return ['select', 'radio', 'checkbox', 'toggle'].indexOf(f.type) >= 0; },
            'A dropdown for each.');
        prop(box, 'per_page', 'Records a page', 'number', l);
        prop(box, 'sort', 'Order by', 'select', l, {choices: [['', 'Newest first (the key)']].concat(fields.map(function (f) {
            return [f.name, f.label || f.name];
        }))});
        prop(box, 'dir', 'Direction', 'select', l, {choices: [['desc', 'Descending'], ['asc', 'Ascending']]});
    }

    // ------------------------------------------------------------ preview and code

    function schedulePreview() {
        clearTimeout(previewTimer);
        previewTimer = setTimeout(runPreview, 350);
    }

    function runPreview() {
        var css = $('cssSel').value;
        var sent = JSON.parse(JSON.stringify(design));
        api('preview', {design: sent, css: css}).then(function (r) {
            lastPreview = r;
            var d = r.design;
            var kindName = ({page: 'page', module: 'module', modal: 'modal', api: 'JSON API'}[d.kind || 'page'])
                + (d.stack === 'livewire' ? ' \u00b7 Livewire' : '') + (d.api ? ' + API' : '');
            $('viewInfo').innerHTML = esc(r.view || '') + (d.only_view ? '' : ' \u00b7 ' + esc(d.kind === 'api' ? '/api/'
                + (d.route || '').replace(/^.*\//, '') : d.route)) + '<span class="badge">'
                + kindName + '</span>';
            fillCodeFiles(r.files || []);
            var linkSig = JSON.stringify((r.js && r.js.links) || {}) + JSON.stringify(Object.keys(r.includes || {}).map(function (k) {
                return k + ':' + (r.includes[k].fields || 0) + ':' + (r.includes[k].missing ? 1 : 0);
            }));
            if (linkSig !== lastLinkSig) {
                lastLinkSig = linkSig;
                render();
                renderProps();
            }
            handwritten = !!r.handwritten;
            if (d.stack && !design.stack) {
                design.stack = d.stack;
            }
            if (d.kind === 'module' && d.list && (design.kind || 'page') === 'module'
                && !(design.list && design.list.columns && design.list.search && design.list.filters)) {
                design.list = d.list; // the defaults the IDE chose: shown ticked in the Page tab
                renderPage();
            }
            showCode();
            var warn = (r.warnings || []).slice();
            renderWarnings(warn, r.blocked);
            if ($('liveChk').checked && !r.blocked) {
                return api('live', {design: sent, css: css, on: true}).then(function (l) {
                    if (!l.same) {
                        status('Live: wrote ' + l.written + (appVisible() ? ' \u00b7 the app is reloading.' : ' \u00b7 refresh '
                            + 'the page in your app (or open the App tab).'), 'ok');
                        reloadApp();
                    }
                });
            }
        }).catch(fail);
    }

    function renderWarnings(warn, blocked) {
        var box = $('tab-code');
        var old = box.querySelectorAll('.warnings, .blocked');
        old.forEach(function (o) { o.remove(); });
        if (blocked) {
            var b = document.createElement('div');
            b.className = 'blocked';
            b.textContent = blocked;
            box.insertBefore(b, box.firstChild);
        }
        if (warn.length) {
            var w = document.createElement('div');
            w.className = 'warnings';
            w.textContent = warn.join(' ');
            box.insertBefore(w, box.firstChild);
        }
    }

    function fillCodeFiles(files) {
        var sel = $('codeFile');
        var keep = codeKind;
        sel.innerHTML = '';
        files.forEach(function (f) {
            var o = document.createElement('option');
            o.value = f.path;
            o.textContent = f.path.replace(/^resources\/views\//, '').replace(/^app\/Http\/Controllers\//, '');
            sel.appendChild(o);
        });
        var paths = files.map(function (f) { return f.path; });
        codeKind = paths.indexOf(keep) >= 0 ? keep : (paths[0] || '');
        sel.value = codeKind;
    }

    function showCode() {
        if (!lastPreview) {
            return;
        }
        var f = (lastPreview.files || []).filter(function (x) { return x.path === codeKind; })[0];
        $('code').textContent = f ? f.text : '';
        $('codePath').textContent = f ? f.path : '';
    }

    function showTab(name) {
        document.querySelectorAll('.side .tabs button').forEach(function (b) {
            b.classList.toggle('on', b.dataset.tab === name);
        });
        ['props', 'page', 'code'].forEach(function (t) {
            $('tab-' + t).hidden = t !== name;
        });
    }

    // ------------------------------------------------------------ server state

    function loadState() {
        return api('state').then(function (s) {
            server = s;
            $('project').textContent = '\u00b7 ' + s.project;
            fillSelect($('openSel'), 'Open...', s.designs);
            fillSelect($('tableSel'), s.tablesFromDatabase ? 'From a table...' : 'From a table (migrations)...', s.tables);
            $('btnReadDb').hidden = !!s.tablesFromDatabase;
            fillSelect($('viewSel'), 'Open a Blade view...', s.views);
            $('askInfo').textContent = s.ai ? 'Rules first (no AI); ' + (s.aiName || 'the AI') + ' helps only when the rules cannot do it.'
                : 'The AI is off: the rules make pages from lists of fields and simple changes.';
            return s;
        });
    }

    function fillSelect(sel, first, items) {
        sel.innerHTML = '';
        var o = document.createElement('option');
        o.value = '';
        o.textContent = first;
        sel.appendChild(o);
        (items || []).forEach(function (i) {
            var x = document.createElement('option');
            x.value = i;
            x.textContent = i;
            sel.appendChild(x);
        });
    }

    function confirmLose() {
        return !dirty || window.confirm('The page has changes that are not saved. Continue anyway?');
    }

    function save() {
        api('save', {design: design}).then(function (r) {
            design = r.design;
            dirty = false;
            render();
            renderPage();
            status(r.message, 'ok');
            return loadState();
        }).catch(fail);
    }

    function build() {
        status('Building the files ...');
        api('build', {design: design, css: $('cssSel').value}).then(function (r) {
            design = r.design || design;
            render();
            renderPage();
            status(r.message + (r.files ? ' ' + r.files.join(', ') : ''), 'ok');
        }).catch(fail);
    }

    function ask(kind) {
        var text = $('askText').value.trim();
        if (!text) {
            $('askText').focus();
            return;
        }
        if (kind === 'describe' && !confirmLose()) {
            return;
        }
        $('btnAskNew').disabled = true;
        $('btnAskChange').disabled = true;
        status(server.ai ? 'Working (rules first; the AI only if needed) ...' : 'Working ...');
        api(kind, kind === 'describe' ? {text: text} : {design: design, text: text}).then(function (r) {
            if (r.design) {
                setDesign(r.design, r.message);
                $('askText').value = '';
            } else {
                status(r.message, 'err');
            }
            $('askInfo').textContent = r.message + ((r.warnings || []).length ? ' ' + r.warnings.join(' ') : '');
        }).catch(fail).then(function () {
            $('btnAskNew').disabled = false;
            $('btnAskChange').disabled = false;
        });
    }

    // ------------------------------------------------------------ the app view

    function appVisible() {
        return !$('apppane').hidden;
    }

    function defaultAppUrl() {
        if (design.preview_url) {
            return design.preview_url;
        }
        var base = (server.appUrl || 'http://127.0.0.1:8000').replace(/\/+$/, '');
        return design.only_view || design.kind === 'modal' || design.kind === 'api' ? base + '/' : base + (design.route || '/');
    }

    function reloadApp() {
        if (!appVisible()) {
            return;
        }
        var url = $('appUrl').value.trim() || defaultAppUrl();
        $('appFrame').src = url + (url.indexOf('?') < 0 ? '?' : '&') + '_jrb=' + Date.now();
    }

    function showView(which) {
        document.querySelectorAll('.viewtabs button').forEach(function (b) {
            b.classList.toggle('on', b.dataset.view === which);
        });
        $('canvas').hidden = which !== 'design';
        $('apppane').hidden = which !== 'app';
        if (which === 'app') {
            if (!$('appUrl').value) {
                $('appUrl').value = defaultAppUrl();
            }
            reloadApp();
        }
    }

    // ------------------------------------------------------------ start

    function palette() {
        Object.keys(PARTS).forEach(function (key) {
            var p = PARTS[key];
            var box = document.querySelector('.palette .items[data-group="' + p.g + '"]');
            var el = document.createElement('div');
            el.className = 'item';
            el.draggable = true;
            el.title = 'Drag onto the page (or double-click to add at the end)';
            el.innerHTML = '<span class="ic">' + esc(p.ic) + '</span>' + esc(p.t);
            el.addEventListener('dragstart', function (e) {
                dragData = 'new:' + key;
                e.dataTransfer.setData('text/plain', dragData);
                e.dataTransfer.effectAllowed = 'copy';
            });
            el.addEventListener('dragend', clearMarks);
            el.addEventListener('dblclick', function () { addAtEnd(key); });
            box.appendChild(el);
        });
    }

    /** Double-click in the palette: the selected container, else the first form, else the page. */
    function addAtEnd(key) {
        var n = prepare(PARTS[key].make());
        var target = null;
        var info = selId ? find(selId) : null;
        if (info && ['form', 'card', 'col', 'tab'].indexOf(info.node.type) >= 0) {
            target = kids(info.node);
        } else if (info && info.node.type !== 'row' && info.node.type !== 'tabs') {
            target = info.list;
        }
        if (!target) {
            var form = null;
            walk(design, function (x) {
                if (x.type === 'form') {
                    form = x;
                    return false;
                }
            });
            target = form && n.type !== 'form' ? kids(form) : kids(design);
        }
        if (n.type === 'form' && listInForm(target)) {
            target = kids(design);
        }
        var at = target.length;
        if (n.type !== 'submit' && n.type !== 'button') {
            for (var k = 0; k < target.length; k++) {
                if (target[k].type === 'submit') {
                    at = k;
                    break;
                }
            }
        }
        target.splice(at, 0, n);
        selId = n.id;
        changed();
    }

    function wire() {
        document.querySelectorAll('.viewtabs button').forEach(function (b) {
            b.addEventListener('click', function () { showView(b.dataset.view); });
        });
        $('btnAppReload').addEventListener('click', reloadApp);
        $('btnAppOpen').addEventListener('click', function () {
            window.open($('appUrl').value.trim() || defaultAppUrl(), '_blank');
        });
        $('appUrl').addEventListener('change', function (e) {
            design.preview_url = e.target.value.trim();
            dirty = true;
            reloadApp();
        });
        $('jsCancel').addEventListener('click', function () { closeJs(false); });
        $('jsUpdate').addEventListener('click', updateJs);
        $('jsOpen').addEventListener('click', function () {
            var j = jsSections.filter(function (x) { return x.code; })[0];
            if (j) {
                api('openfile', {file: j.code.file, line: j.code.startLine}).then(function (r) { status(r.message, 'ok'); }).catch(fail);
            }
        });
        $('jsModal').addEventListener('keydown', function (e) {
            if (e.key === 'Escape') {
                e.stopPropagation();
                closeJs(false);
            } else if ((e.ctrlKey || e.metaKey) && e.key.toLowerCase() === 's') {
                e.preventDefault();
                e.stopPropagation();
                updateJs();
            }
        });
        $('btnUndo').addEventListener('click', undo);
        $('btnRedo').addEventListener('click', redo);
        $('btnSave').addEventListener('click', save);
        $('btnBuild').addEventListener('click', build);
        $('btnNew').addEventListener('click', function () {
            if (confirmLose()) {
                api('new', {title: 'New page'}).then(function (r) {
                    setDesign(r.design, 'A new page.');
                    dirty = false;
                }).catch(fail);
            }
        });
        $('openSel').addEventListener('change', function (e) {
            var name = e.target.value;
            e.target.value = '';
            if (name && confirmLose()) {
                api('open', {name: name}).then(function (r) {
                    setDesign(r.design, 'Opened ' + name + '.');
                    dirty = false;
                }).catch(fail);
            }
        });
        $('tableSel').addEventListener('change', function (e) {
            var t = e.target.value;
            e.target.value = '';
            if (t && confirmLose()) {
                api('table', {table: t}).then(function (r) {
                    setDesign(r.design, r.message);
                }).catch(fail);
            }
        });
        $('btnReadDb').addEventListener('click', function () {
            status('Reading the database structure (tables and columns, no rows) ...');
            api('readdb', {}).then(function () {
                return loadState();
            }).then(function () {
                status('Read the database tables.', 'ok');
            }).catch(fail);
        });
        $('cssSel').addEventListener('change', schedulePreview);
        $('liveChk').addEventListener('change', function (e) {
            if (e.target.checked && handwritten && !window.confirm('Live writes ' + design.source_view + ' (written by hand) '
                + 'on every change, without the review. NetBeans offers Undo when you turn Live off. Continue?')) {
                e.target.checked = false;
                return;
            }
            if (e.target.checked) {
                status('Live: the Blade view is written on every change (Build page makes the controller and routes).');
                schedulePreview();
            } else {
                api('live', {design: design, on: false}).then(function (r) { status(r.message, 'ok'); }).catch(fail);
            }
        });
        $('pageTitle').addEventListener('input', function (e) {
            design.title = e.target.value;
            dirty = true;
            schedulePreview();
        });
        $('pageTitle').addEventListener('change', function () { changed(); });
        $('btnAskNew').addEventListener('click', function () { ask('describe'); });
        $('btnAskChange').addEventListener('click', function () { ask('change'); });
        $('askText').addEventListener('keydown', function (e) {
            if (e.key === 'Enter') {
                ask(e.ctrlKey ? 'describe' : 'change');
            }
        });
        document.querySelectorAll('.side .tabs button').forEach(function (b) {
            b.addEventListener('click', function () { showTab(b.dataset.tab); });
        });
        $('codeFile').addEventListener('change', function (e) {
            codeKind = e.target.value;
            showCode();
        });
        $('viewSel').addEventListener('change', function (e) {
            var v = e.target.value;
            e.target.value = '';
            if (v && confirmLose()) {
                status('Reading ' + v + ' ...');
                api('import', {view: v}).then(function (r) {
                    setDesign(r.design, r.message);
                    if ((r.warnings || []).length) {
                        $('askInfo').textContent = r.warnings.join(' ');
                    }
                }).catch(fail);
            }
        });
        $('btnCopy').addEventListener('click', function () {
            navigator.clipboard.writeText($('code').textContent).then(function () { status('Copied.', 'ok'); }, fail);
        });
        $('canvas').addEventListener('click', function () {
            selId = null;
            document.querySelectorAll('.node.sel').forEach(function (e) { e.classList.remove('sel'); });
            renderProps();
        });
        document.addEventListener('keydown', function (e) {
            var typing = /INPUT|TEXTAREA|SELECT/.test(document.activeElement.tagName)
                || document.activeElement.isContentEditable;
            if ((e.ctrlKey || e.metaKey) && e.key.toLowerCase() === 's') {
                e.preventDefault();
                save();
            } else if (typing) {
                return;
            } else if ((e.ctrlKey || e.metaKey) && e.key.toLowerCase() === 'z') {
                e.preventDefault();
                undo();
            } else if ((e.ctrlKey || e.metaKey) && e.key.toLowerCase() === 'y') {
                e.preventDefault();
                redo();
            } else if (selId && (e.key === 'Delete' || e.key === 'Backspace')) {
                e.preventDefault();
                var info = find(selId);
                if (info && info.node.type !== 'col' && info.node.type !== 'tab') {
                    remove(selId);
                }
            } else if (selId && (e.ctrlKey || e.metaKey) && e.key.toLowerCase() === 'd') {
                e.preventDefault();
                duplicate(selId);
            } else if (selId && e.altKey && (e.key === 'ArrowUp' || e.key === 'ArrowDown')) {
                e.preventDefault();
                move(selId, e.key === 'ArrowUp' ? -1 : 1);
            }
        });
        window.addEventListener('beforeunload', function (e) {
            if (dirty) {
                e.preventDefault();
                e.returnValue = '';
            }
        });
    }

    palette();
    wire();
    loadState().then(function () {
        var open = new URLSearchParams(location.search).get('open');
        return open ? api('open', {name: open}) : api('new', {title: 'New page'});
    }).then(function (r) {
        setDesign(r.design, 'Ready. Drag parts onto the page, or describe it below.');
        dirty = false;
    }).catch(fail);
})();
