/* 見積りシミュレーション (/configure)。組み合わせの条件はサーバーが判定し、ここは結果と完成イメージを表示する。 */
(function () {
    var LABELS = { FRAME: 'フレーム', MOTOR: 'モーター', PROP: 'プロペラ', BATTERY: 'バッテリー',
        FC: 'フライトコントローラー', CAMERA: 'カメラ', SENSOR: 'センサー',
        GUARD: 'プロペラガード', ESC: 'ESC', CANOPY: 'キャノピー', LED: 'LED', BUZZER: 'ブザー',
        STORAGE: 'SD カード', PAD: 'ランディングパッド', CONTROLLER: '送信機', GOGGLES: 'ゴーグル',
        SPARE: '予備バッテリー', CHARGER: '充電器', CASE: 'ケース', CARE: '保証サービス' };
    var HIDDEN = ['FEE', 'BASE'];
    var SVG = 'http://www.w3.org/2000/svg';
    var catalog = { parts: [], catalogVersion: 0 };
    var baseId = new URLSearchParams(window.location.search).get('base');
    var selected = {};          // 区分 -> partId
    var category = null;
    var step = 1;
    var quote = null;
    var sending = false;
    var sequence = 0;

    function quantity() { return parseInt($('#quantity').val(), 10); }
    function partIds() { return Object.keys(selected).map(function (c) { return selected[c]; }); }
    function part(id) { return catalog.parts.filter(function (p) { return p.partId === id; })[0]; }
    function name(id) { return String(id).replace(/_/g, '-'); }
    function money(v) { return '$' + Number(v).toFixed(2); }
    function due(at) { return at ? new Date(at).toLocaleTimeString() + ' ごろ' : '確認中'; }
    function post(url, body) {
        return $.ajax({ type: 'POST', url: url, data: JSON.stringify(body), contentType: 'application/json',
            dataType: 'json', timeout: 20000 });
    }
    function categories() {
        var list = [];
        catalog.parts.forEach(function (p) {
            if (p.active && HIDDEN.indexOf(p.category) < 0 && list.indexOf(p.category) < 0) { list.push(p.category); }
        });
        return list;
    }

    /* ---------- 完成イメージ (独自の図。選んだ部品ごとに描き足す) ---------- */
    function draw(tag, attributes) {
        var node = document.createElementNS(SVG, tag);
        Object.keys(attributes).forEach(function (k) { node.setAttribute(k, attributes[k]); });
        document.getElementById('preview').appendChild(node);
        return node;
    }
    function renderPreview() {
        var base = part(baseId);
        $('#preview').empty();
        var $chips = $('#chips').empty();
        if (!base) { $('#model_name').text('-'); return; }
        $('#model_name').text(name(base.partId));
        partIds().forEach(function (id) { if (part(id)) { $chips.append($('<li>').text(part(id).name)); } });

        var size = { S: 0.8, M: 0.95, L: 1.1 }[base.attributes.size] || 1;
        var body = base.series === 'A10PRO' ? '#dc2626' : '#f8fafc';
        var motor = selected.MOTOR === 'MOTOR_HEAVY' ? 30 : selected.MOTOR === 'MOTOR_STD' ? 23 : 17;
        var motorColor = selected.MOTOR ? '#0891b2' : '#475569';
        var blade = (selected.PROP === 'PROP_LARGE' ? 98 : selected.PROP === 'PROP_MID' ? 78 : 62) * size;
        var arm = selected.FRAME ? 20 : 13;
        var armColor = selected.FRAME ? '#0f172a' : '#334155';
        var cx = 320, cy = 190, dx = 190 * size, dy = 95 * size;
        var rotors = [[cx - dx, cy - dy], [cx + dx, cy - dy], [cx - dx, cy + dy * 0.55], [cx + dx, cy + dy * 0.55]];

        draw('ellipse', { cx: cx, cy: 355, rx: 190 * size, ry: 18, fill: '#000', opacity: 0.18 });
        rotors.forEach(function (r) {
            draw('line', { x1: cx, y1: cy, x2: r[0], y2: r[1], stroke: armColor, 'stroke-width': arm, 'stroke-linecap': 'round' });
        });
        rotors.forEach(function (r) {
            draw('rect', { x: r[0] - motor / 2, y: r[1] - motor, width: motor, height: motor * 1.3, rx: 5, fill: motorColor });
            draw('ellipse', { cx: r[0], cy: r[1] - motor - 4, rx: blade, ry: blade * 0.16,
                fill: selected.PROP ? '#22d3ee' : '#1e293b', opacity: 0.55 });
            draw('circle', { cx: r[0], cy: r[1] - motor - 4, r: 6, fill: '#0f172a' });
        });
        if (selected.PAD) {
            draw('ellipse', { cx: cx, cy: 346, rx: selected.PAD === 'PAD_L' ? 230 : 170, ry: 30, fill: '#2563eb', opacity: 0.45 });
        }
        if (selected.GUARD) {
            rotors.forEach(function (r) {
                draw('ellipse', { cx: r[0], cy: r[1] - motor - 4, rx: blade + 10, ry: blade * 0.16 + 9,
                    fill: 'none', stroke: '#0f172a', 'stroke-width': 4 });
            });
        }
        // 脚
        [-1, 1].forEach(function (s) {
            draw('path', { d: 'M' + (cx + s * 45) + ' ' + (cy + 30) + ' L' + (cx + s * 78) + ' 330 m-26 0 l52 0',
                stroke: '#334155', 'stroke-width': 8, fill: 'none', 'stroke-linecap': 'round' });
        });
        if (selected.BATTERY) {
            var h = selected.BATTERY === 'BATTERY_6S' ? 34 : selected.BATTERY === 'BATTERY_4S' ? 26 : 18;
            draw('rect', { x: cx - 48, y: cy + 30, width: 96, height: h, rx: 6, fill: '#f59e0b' });
        }
        draw('ellipse', { cx: cx, cy: cy, rx: 92 * size, ry: 48 * size, fill: body, stroke: '#0f172a', 'stroke-width': 4 });
        draw('ellipse', { cx: cx, cy: cy - 14 * size, rx: 54 * size, ry: 22 * size, fill: '#1e293b', opacity: 0.85 });
        if (selected.CANOPY) {
            draw('path', { d: 'M' + (cx - 50 * size) + ' ' + (cy - 8) + ' Q' + cx + ' ' + (cy - 78 * size) + ' '
                + (cx + 50 * size) + ' ' + (cy - 8) + ' Z', fill: '#475569', opacity: 0.9 });
        }
        if (selected.ESC) { draw('rect', { x: cx - 26, y: cy + 6, width: 52, height: 12, rx: 3, fill: '#16a34a' }); }
        if (selected.LED) {
            for (var i = -3; i <= 3; i++) { draw('circle', { cx: cx + i * 20 * size, cy: cy + 26 * size, r: 4, fill: '#f472b6' }); }
        }
        if (selected.BUZZER) { draw('circle', { cx: cx + 66 * size, cy: cy, r: 8, fill: '#f59e0b' }); }
        if (selected.STORAGE) { draw('rect', { x: cx - 74 * size, y: cy - 6, width: 14, height: 12, fill: '#1d4ed8' }); }
        if (selected.FC) {
            draw('rect', { x: cx - 16, y: cy - 24, width: 32, height: 18, rx: 3,
                fill: selected.FC === 'FC_PRO' ? '#a855f7' : '#22c55e' });
        }
        if (selected.SENSOR === 'SENSOR_LIDAR') {
            draw('rect', { x: cx - 24, y: cy - 74 * size, width: 48, height: 30, rx: 8, fill: '#0f172a' });
            draw('rect', { x: cx - 24, y: cy - 74 * size + 11, width: 48, height: 7, fill: '#22d3ee' });
        } else if (selected.SENSOR) {
            draw('line', { x1: cx, y1: cy - 30, x2: cx, y2: cy - 82 * size, stroke: '#0f172a', 'stroke-width': 4 });
            draw('ellipse', { cx: cx, cy: cy - 82 * size, rx: 20, ry: 9, fill: '#38bdf8', stroke: '#0f172a', 'stroke-width': 3 });
        }
        if (selected.CAMERA) {
            var big = selected.CAMERA === 'CAMERA_4K';
            var y = cy + (selected.BATTERY ? 84 : 66);
            draw('rect', { x: cx - 6, y: cy + 40, width: 12, height: y - cy - 40, fill: '#334155' });
            draw('rect', { x: cx - (big ? 34 : 24), y: y, width: big ? 68 : 48, height: big ? 46 : 34, rx: 10, fill: '#0f172a' });
            draw('circle', { cx: cx, cy: y + (big ? 23 : 17), r: big ? 16 : 11, fill: '#38bdf8', stroke: '#e2e8f0', 'stroke-width': 3 });
        }
    }

    /* ---------- 選択 ---------- */
    function tile(p, isSelected, reason, price) {
        var $tile = $('<button type="button" class="cfg-tile">').attr('data-id', p.partId)
            .toggleClass('selected', isSelected).prop('disabled', !!reason).attr('aria-pressed', isSelected);
        if (p.category === 'BASE') {
            $tile.append($('<img alt="">').attr('src', p.series === 'A10PRO' ? '/images/drone3.svg' : '/images/drone1.svg'));
        }
        $tile.append($('<strong>').text(p.category === 'BASE' ? name(p.partId) : p.name))
            .append($('<small>').text(price));
        if (reason) { $tile.append($('<small class="reason">').text(reason)); }
        return $tile;
    }
    function renderBases() {
        var $bases = $('#bases').empty();
        catalog.parts.filter(function (p) { return p.category === 'BASE' && p.active; }).forEach(function (p) {
            $bases.append(tile(p, p.partId === baseId, null,
                money(p.price) + (p.series === 'A10PRO' ? ' ・ Pro (赤)' : ' ・ 標準 (白)')));
        });
        if (!$bases.children().length) { $bases.append($('<p class="ds-muted">').text('部品カタログがまだ届いていません。')); }
    }
    function renderOptions() {
        var list = categories();
        if (list.indexOf(category) < 0) { category = list[0]; }
        var $tabs = $('#category_tabs').empty();
        list.forEach(function (c) {
            $tabs.append($('<button type="button">').attr('data-category', c).toggleClass('active', c === category)
                .text((LABELS[c] || c) + (selected[c] ? ' ✓' : '')));
        });
        var $options = $('#options').empty();
        catalog.parts.filter(function (p) { return p.active && p.category === category; }).forEach(function (p) {
            $options.append(tile(p, selected[category] === p.partId, quote && quote.disabled[p.partId],
                '+' + money(p.price)));
        });
    }

    function render() {
        renderBases();
        renderOptions();
        renderPreview();
        $('.cfg-steps li').each(function () { $(this).toggleClass('active', $(this).data('step') === step); });
        $('.cfg-pane').each(function () { $(this).prop('hidden', $(this).data('pane') !== step); });
        $('#prev').prop('disabled', step === 1);
        $('#next').toggle(step < 3);
        if (!quote) { return; }

        var base = part(baseId);
        var $rows = $('#breakdown').empty();
        [base].concat(partIds().map(part)).forEach(function (p) {
            if (p) { $rows.append($('<tr>').append($('<td>').text(p.category === 'BASE' ? name(p.partId) : p.name),
                $('<td class="text-right">').text(money(p.price)))); }
        });
        var price = Number(quote.price) * quantity();
        var expressPrice = price + Number(quote.expressFee) * quantity();
        $('#normal_price').text(price.toFixed(2));
        $('#normal_due').text(due(quote.normalDueAt));
        $('#express_price').text(expressPrice.toFixed(2));
        $('#express_due').text(quote.expressAvailable ? due(quote.expressDueAt) : '今は選べません');
        $('#express').prop('disabled', !quote.expressAvailable);
        if (!quote.expressAvailable) { $('input[value=NORMAL]').prop('checked', true); }
        var express = $('#express').prop('checked');
        $('#total').text(base ? money(express ? expressPrice : price) : '-');
        $('#total_due').text(base ? due(express ? quote.expressDueAt : quote.normalDueAt) : '-');
        var $errors = $('#errors').empty();
        quote.errors.forEach(function (e) { $errors.append($('<li>').text(e)); });
        $('#submit').prop('disabled', sending || quote.errors.length > 0);
    }

    function refresh() {
        var current = ++sequence;
        post('/configure/quote', { base: baseId, partIds: partIds(), quantity: quantity() }).done(function (q) {
            if (current !== sequence) { return; }
            quote = q;
            // 前に選んだ部品が条件に合わなくなったら外して、もう一度計算する
            var removed = Object.keys(selected).filter(function (c) { return q.disabled[selected[c]]; });
            removed.forEach(function (c) { delete selected[c]; });
            if (removed.length) { refresh(); return; }
            if (q.catalogVersion !== catalog.catalogVersion) { load(); return; }
            render();
        });
    }

    function load() {
        $.getJSON('/configure/catalog').done(function (c) {
            catalog = c;
            if (!part(baseId)) {
                var first = c.parts.filter(function (p) { return p.category === 'BASE' && p.active; })[0];
                baseId = first ? first.partId : null;
            }
            render();
            refresh();
        });
    }

    $('#bases').on('click', '.cfg-tile', function () { baseId = $(this).data('id'); refresh(); });
    $('#category_tabs').on('click', 'button', function () { category = $(this).data('category'); render(); });
    $('#options').on('click', '.cfg-tile', function () {
        var id = $(this).data('id');
        if (selected[category] === id) { delete selected[category]; } else { selected[category] = id; }
        refresh();
    });
    $('.cfg-steps').on('click', 'li', function () { step = $(this).data('step'); render(); });
    $('#prev').on('click', function () { step = Math.max(1, step - 1); render(); });
    $('#next').on('click', function () { step = Math.min(3, step + 1); render(); });
    $('#quantity').on('change', refresh);
    $('input[name=delivery]').on('change', render);

    $('#build_form').on('submit', function (event) {
        event.preventDefault();
        if (sending || !quote) { return; }
        sending = true;
        $('#submit').prop('disabled', true);
        post('/configure/order', {
            name: $('#name').val(), base: baseId, partIds: partIds(), quantity: quantity(),
            deliveryOption: $('input[name=delivery]:checked').val(), catalogVersion: catalog.catalogVersion
        }).done(function (r) {
            $('#result').attr('class', 'alert alert-success').empty()
                .append(document.createTextNode('ご注文を受け付けました。購入番号 '
                    + r.orderId.slice(0, 8).toUpperCase() + ' '))
                .append($('<a href="/#statusboard">').text('注文状況を見る')).show();
        }).fail(function (xhr) {
            $('#result').attr('class', 'alert alert-danger')
                .text((xhr.responseJSON && xhr.responseJSON.message) || '注文を送信できませんでした。').show();
            load();
        }).always(function () {
            sending = false;
            refresh();
        });
    });

    load();
    setInterval(refresh, 10000);   // 納期の目安を更新する
}());
