/* 見積りシミュレーション (/configure)。組み合わせの条件はサーバーが判定し、ここは結果と完成イメージを表示する。 */
(function () {
    var LABELS = { COLOR: '外装色', FRAME: 'フレーム', MOTOR: 'モーター', PROP: 'プロペラ', BATTERY: 'バッテリー',
        FC: 'フライトコントローラー', CAMERA: 'カメラ', SENSOR: 'センサー',
        GUARD: 'プロペラガード', ESC: 'ESC', CANOPY: 'キャノピー', LED: 'LED', BUZZER: 'ブザー',
        STORAGE: 'SD カード', PAD: 'ランディングパッド', CONTROLLER: '送信機', GOGGLES: 'ゴーグル',
        SPARE: '予備バッテリー', CHARGER: '充電器', CASE: 'ケース', CARE: '保証サービス' };
    var HIDDEN = ['FEE', 'BASE', 'COLOR'];
    var SVG = 'http://www.w3.org/2000/svg';
    var catalog = { parts: [], catalogVersion: 0 };
    var baseId = new URLSearchParams(window.location.search).get('base');
    var selected = {};          // 区分 -> partId
    var category = '';   // '' はすべて
    var step = 1;
    var quote = null;
    var holdId = null;
    var holdUntil = 0;
    var sending = false;
    var sequence = 0;

    // 在庫の表示。まだ届いていなければ出さない
    function stockLabel(id) {
        var n = quote && quote.stock ? quote.stock[id] : undefined;
        if (n === undefined) { return null; }
        return $('<small class="cfg-stock">').toggleClass('out', n < 1)
            .text(n < 1 ? '在庫切れ(補充待ち)' : '在庫 ' + n);
    }
    function minutes(seconds) { return seconds < 60 ? seconds + ' 秒' : '約 ' + Math.round(seconds / 60) + ' 分'; }

    // 部品ごとの発送の重み: 取り寄せ、取り付け、なし (同梱)
    function weight(p) {
        var lead = Number(p.attributes.leadSeconds || 0);
        if (lead) { return $('<small class="cfg-ship lead">').text('取り寄せ ' + minutes(lead)); }
        if (p.extraSeconds) { return $('<small class="cfg-ship">').text('取り付け ' + minutes(p.extraSeconds)); }
        return $('<small class="cfg-ship now">').text('すぐ発送');
    }
    // 取り付けも待ちもない構成は、時刻ではなく「すぐ発送」と書く
    function shipping(at) { return quote.extraSeconds === 0 && !quote.waitSeconds ? 'すぐ発送' : due(at); }

    function quantity() { return parseInt($('#quantity').val(), 10); }
    function partIds() { return Object.keys(selected).map(function (c) { return selected[c]; }); }
    function part(id) { return catalog.parts.filter(function (p) { return p.partId === id; })[0]; }
    function name(id) { return String(id).replace(/_/g, '-'); }
    function money(v) { return '$' + Number(v).toFixed(2); }
    function due(at) {
        if (!at) { return '確認中'; }
        var provisional = quote && quote.estimateState === 'PROVISIONAL';
        return relativeDue(at) + (provisional ? ' (暫定)' : '');
    }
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

    /* ---------- 完成イメージ (機体の絵に、選んだ部品を重ねる) ---------- */
    var geometry = {};          // 機体の絵ごとの、ローターの位置
    function draw(tag, attributes) {
        var node = document.createElementNS(SVG, tag);
        Object.keys(attributes).forEach(function (k) { node.setAttribute(k, attributes[k]); });
        document.getElementById('preview').appendChild(node);
        return node;
    }
    var artwork = {};           // 機体の絵の SVG (読み込みは 1 回)
    // 外装色を選んでいれば、機体の絵の外装の色を差し替えて表示する
    function paint(node, url) {
        var color = selected.COLOR && part(selected.COLOR);
        node.setAttribute('href', url);
        if (!color) { return; }
        artwork[url] = artwork[url] || $.ajax({ url: url, dataType: 'text' });
        artwork[url].done(function (svg) {
            var colors = [color.attributes.c1, color.attributes.c2, color.attributes.c3];
            var painted = svg.replace(/(<linearGradient id="shell"[^>]*>)(.*?)(<\/linearGradient>)/, function (all, open, stops, close) {
                var i = 0;
                return open + stops.replace(/stop-color="[^"]*"/g, function () { return 'stop-color="' + colors[i++] + '"'; }) + close;
            }).replace(/(<linearGradient id="shellDark"[^>]*><stop offset="0" stop-color=")[^"]*/, '$1' + colors[2]);
            node.setAttribute('href', 'data:image/svg+xml;charset=utf-8,' + encodeURIComponent(painted));
        });
    }
    function renderPreview() {
        var base = part(baseId);
        $('#preview').empty();
        var $chips = $('#chips, #shop_chips').empty();
        if (!base) { $('#model_name').text('-'); return; }
        $('#model_name').text(name(base.partId));
        partIds().forEach(function (id) { if (part(id)) { $chips.append($('<li>').text(part(id).name)); } });

        var g = geometry[base.partId] || { rotors: [] };
        if (selected.PAD) {
            draw('ellipse', { cx: 300, cy: 408, rx: selected.PAD === 'PAD_L' ? 270 : 200, ry: 30, fill: '#2563eb', opacity: 0.25 });
        }
        // カメラや上部の機器を選んだら、標準の装備がない機体の絵に差し替えて重ねる
        var bare = selected.CAMERA || selected.SENSOR;
        var image = draw('image', { x: 0, y: 0, width: 600, height: 440 });
        paint(image, '/images/base/' + encodeURIComponent(base.partId) + (bare ? '_body' : '') + '.svg');
        g.rotors.forEach(function (r) {
            var turn = 'rotate(' + r[4] + ' ' + r[0] + ' ' + r[1] + ')';
            if (selected.PROP) {
                var k = selected.PROP === 'PROP_LARGE' ? 0.9 : selected.PROP === 'PROP_MID' ? 0.76 : 0.62;
                draw('ellipse', { cx: r[0], cy: r[1] - 16, rx: r[2] * k, ry: r[3] * k, transform: turn, fill: '#22d3ee', opacity: 0.28 });
            }
            if (selected.GUARD) {
                draw('ellipse', { cx: r[0], cy: r[1], rx: r[2] + 14, ry: r[3] + 12, transform: turn,
                    fill: 'none', stroke: '#1f2937', 'stroke-width': 5 });
            }
            if (selected.MOTOR) {
                draw('circle', { cx: r[0], cy: r[1] - 8, r: 7, fill: '#f97316' });
            }
        });
        if (selected.BATTERY) {
            var w = selected.BATTERY === 'BATTERY_6S' ? 110 : selected.BATTERY === 'BATTERY_4S' ? 90 : 70;
            draw('rect', { x: 300 - w / 2, y: 254, width: w, height: 24, rx: 8, fill: '#111827', stroke: '#cbd5e1', 'stroke-width': 2 });
            draw('rect', { x: 310 - w / 2, y: 263, width: w / 2, height: 6, rx: 3, fill: '#f97316' });
        }
        if (selected.LED) {
            for (var i = 0; i < 7; i++) { draw('circle', { cx: 222 + i * 26, cy: 284, r: 5, fill: '#f472b6' }); }
        }
        // 部品の絵をそのまま取り付ける
        function attach(id, x, y, width) {
            var node = draw('image', { x: x - width / 2, y: y - width * 0.375, width: width, height: width * 0.75 });
            node.setAttribute('href', '/images/part/' + encodeURIComponent(id) + '.svg');
        }
        if (selected.SENSOR) { attach(selected.SENSOR, 300, 142, 96); }
        if (selected.CAMERA) { attach(selected.CAMERA, 300, 344, selected.CAMERA === 'CAMERA_4K' ? 130 : 104); }
    }

    /* ---------- 選択 ---------- */
    // 機種の絵がない製品 (カタログに後から足したもの) は、系列の共通の図にする
    function picture(p) {
        var folder = p.category === 'BASE' ? '/images/base/' : '/images/part/';
        var fallback = p.category === 'BASE' ? (p.series === 'A10PRO' ? '/images/drone3.svg' : '/images/drone1.svg')
            : '/images/part/' + encodeURIComponent(p.category) + '.svg';
        // 部品の絵がなければ、区分の絵にする
        return $('<img alt="">').attr('src', folder + encodeURIComponent(p.partId || p.category) + '.svg')
            .one('error', function () { $(this).attr('src', fallback); });
    }
    function bases() { return catalog.parts.filter(function (p) { return p.category === 'BASE' && p.active; }); }

    // 機材を選ぶ画面: 機材のカードを並べ、押すとパーツ選びに進む
    function renderShowroom() {
        var $main = $('#showroom').empty();
        [['A10', 'スタンダード (白)'], ['A10PRO', 'プロ (赤)']].forEach(function (group) {
            var list = bases().filter(function (p) { return p.series === group[0]; });
            if (!list.length) { return; }
            $main.append($('<div class="cfg-head">').append($('<h3>').text(group[1])));
            var $grid = $('<div class="cfg-grid">').appendTo($main);
            list.forEach(function (p) {
                var size = { S: '小型', M: '中型', L: '大型' }[p.attributes.size];
                $('<button type="button" class="cfg-hero">').attr({ 'data-id': p.partId, 'aria-pressed': p.partId === baseId })
                    .toggleClass('selected', p.partId === baseId)
                    .append(picture(p)).append($('<strong>').text(name(p.partId)))
                    .append($('<small>').text([size, p.attributes.payload && '積載 ' + p.attributes.payload + ' g']
                        .filter(Boolean).join(' · ')))
                    .append($('<span class="cfg-hero-price">').text(money(p.price))).append(stockLabel(p.partId)).appendTo($grid);
            });
        });
        if (!$main.children().length) { $main.append($('<p class="ds-muted">').text('部品カタログがまだ届いていません。')); }
    }

    // 色を選ぶ画面
    function renderColors() {
        var base = part(baseId);
        var $colors = $('#colors').empty();
        if (!base) { return; }
        var standard = base.series === 'A10PRO' ? ['プロ標準の赤', '#d4202f'] : ['スタンダードの白', '#f1f3f7'];
        [{ partId: '', name: standard[0], price: 0, attributes: { c2: standard[1] } }]
            .concat(catalog.parts.filter(function (p) { return p.category === 'COLOR' && p.active; }))
            .forEach(function (p) {
                var on = (selected.COLOR || '') === p.partId;
                $colors.append($('<button type="button" class="cfg-color">').attr({ 'data-id': p.partId, 'aria-pressed': on })
                    .toggleClass('selected', on)
                    .append($('<span class="cfg-swatch">').css('background-color', p.attributes.c2))
                    .append($('<span>').text(p.name))
                    .append($('<small>').text(Number(p.price) ? '+' + money(p.price) : '追加費用なし')));
            });
    }

    // コンボ: 区分ごとに、この製品に付けられる中でいちばん上の部品を選ぶ
    function applyCombo(categoriesText) {
        var wanted = categoriesText.split(',');
        post('/configure/quote', { base: baseId, partIds: [], quantity: quantity() }).done(function (q) {
            wanted.forEach(function (c) {
                var fits = catalog.parts.filter(function (p) { return p.active && p.category === c && !q.disabled[p.partId]; });
                if (fits.length) {
                    selected[c] = fits.sort(function (a, b) { return Number(b.price) - Number(a.price); })[0].partId;
                }
            });
            step = 3;
            category = '';
            refresh();
        });
    }

    // オプションを選ぶ画面: 左に絞り込み、右に部品のカード
    function renderOptions() {
        var list = categories();
        if (category && list.indexOf(category) < 0) { category = ''; }
        var $list = $('#category_list').empty();
        [''].concat(list).forEach(function (c) {
            $list.append($('<button type="button">').attr('data-category', c).toggleClass('active', c === category)
                .text((c ? LABELS[c] || c : 'すべて') + (selected[c] ? ' ✓' : '')));
        });

        var fitOnly = $('#fit_only').prop('checked');
        var goods = catalog.parts.filter(function (p) {
            return p.active && HIDDEN.indexOf(p.category) < 0 && (!category || p.category === category)
                && (!fitOnly || !(quote && quote.disabled[p.partId]));
        });
        var order = $('#sort').val();
        if (order) {
            goods.sort(function (a, b) { return (Number(a.price) - Number(b.price)) * (order === 'asc' ? 1 : -1); });
        }
        $('#count').text(goods.length + ' 点の部品');
        var $options = $('#options').empty();
        goods.forEach(function (p) {
            var on = selected[p.category] === p.partId;
            var reason = quote && quote.disabled[p.partId];
            var $card = $('<button type="button" class="cfg-good">').attr({ 'data-id': p.partId,
                'data-category': p.category, 'aria-pressed': on }).toggleClass('selected', on).prop('disabled', !!reason)
                .append($('<span class="cfg-good-shot">').append(picture(p)))
                .append($('<span class="cfg-good-name">').text(p.name))
                .append($('<span class="cfg-good-price">').text(money(p.price))).append(stockLabel(p.partId))
                .append(weight(p));
            if (reason) { $card.append($('<span class="reason">').text(reason)); }
            else { $card.append($('<span class="cfg-good-add">').text(on ? '✓' : '+')); }
            $options.append($card);
        });
    }

    function render() {
        renderShowroom();
        renderColors();
        renderOptions();
        renderPreview();
        $('.cfg-steps li').each(function () { $(this).toggleClass('active', $(this).data('step') === step); });
        $('.cfg-pane').each(function () { $(this).prop('hidden', $(this).data('pane') !== step); });
        $('#workbench').prop('hidden', step !== 2 && step !== 4);
        // 完成イメージは、オプションを選ぶ間は絞り込みの上に置く
        $(step === 3 ? '#filter_stage' : '#stage_home').append($('.cfg-stage'));
        $('#prev').prop('disabled', step === 1);
        $('#next').toggle(step < 4);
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
        $('#normal_due').text(shipping(quote.normalDueAt));
        $('#express_price').text(expressPrice.toFixed(2));
        $('#express_due').text(quote.expressAvailable ? due(quote.expressDueAt) : '今は選べません');
        $('#express').prop('disabled', !quote.expressAvailable);
        if (!quote.expressAvailable) { $('input[value=NORMAL]').prop('checked', true); }
        var express = $('#express').prop('checked');
        $('#total').text(base ? money(express ? expressPrice : price) : '-');
        $('#total_due').text(base ? shipping(express ? quote.expressDueAt : quote.normalDueAt)
            + (quote.waiting.length ? ' (補充待ち)' : quote.waitSeconds ? ' (取り寄せ)' : '') : '-');
        var $waiting = $('#waiting').empty().prop('hidden', !quote.waiting.length);
        if (quote.waiting.length) {
            $waiting.text(quote.waiting.join('、') + ' は在庫が足りないため、補充を待って製造します。発送の目安に補充の'
                + minutes(quote.waitSeconds) + 'を含みます。特急は選べません。');
        }
        var $errors = $('#errors').empty();
        quote.errors.forEach(function (e) { $errors.append($('<li>').text(e)); });
        $('#submit').prop('disabled', sending || quote.errors.length > 0);
    }

    function refresh() {
        var current = ++sequence;
        post('/configure/quote', { base: baseId, partIds: partIds(), quantity: quantity(), holdId: holdId })
            .done(function (q) {
                if (current !== sequence) { return; }
                quote = q;
                holdId = q.holdId || null;
                holdUntil = q.holdId ? Date.now() + q.holdSeconds * 1000 : 0;
                countdown();
                // 前に選んだ部品が条件に合わなくなったら外して、もう一度計算する
                var removed = Object.keys(selected).filter(function (c) { return q.disabled[selected[c]]; });
                removed.forEach(function (c) { delete selected[c]; });
                if (removed.length) { refresh(); return; }
                if (q.catalogVersion !== catalog.catalogVersion) { load(); return; }
                render();
            });
    }

    /* 取り置きの残り時間。切れたら見積りを取り直す */
    function countdown() {
        $('#hold').prop('hidden', !holdUntil);
        if (!holdUntil) { return; }
        var left = Math.max(0, Math.round((holdUntil - Date.now()) / 1000));
        $('#hold_left').text(Math.floor(left / 60) + ':' + ('0' + left % 60).slice(-2));
        if (!left) {
            holdId = null;
            holdUntil = 0;
            refresh();
        }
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

    $('#showroom').on('click', '.cfg-hero', function () { baseId = $(this).data('id'); step = 2; render(); refresh(); });
    $('#colors').on('click', '.cfg-color', function () {
        var id = String($(this).data('id'));
        if (id) { selected.COLOR = id; } else { delete selected.COLOR; }
        render();
        refresh();
    });
    $('#combos').on('click', '.cfg-combo', function () { applyCombo(String($(this).data('categories'))); });
    $('#category_list').on('click', 'button', function () { category = String($(this).data('category')); render(); });
    $('#fit_only, #sort').on('change', render);
    $('#options').on('click', '.cfg-good', function () {
        var c = $(this).data('category'), id = $(this).data('id');
        if (selected[c] === id) { delete selected[c]; } else { selected[c] = id; }
        refresh();
    });
    $('.cfg-steps').on('click', 'li', function () { step = $(this).data('step'); render(); });
    $('#prev').on('click', function () { step = Math.max(1, step - 1); render(); });
    $('#next').on('click', function () { step = Math.min(4, step + 1); render(); });
    $('#quantity').on('change', refresh);
    $('input[name=delivery]').on('change', render);

    $('#build_form').on('submit', function (event) {
        event.preventDefault();
        if (sending || !quote) { return; }
        sending = true;
        $('#submit').prop('disabled', true);
        localStorage.setItem('order_name', $('#name').val().trim()); // 購入履歴で使う
        post('/configure/order', {
            name: $('#name').val(), base: baseId, partIds: partIds(), quantity: quantity(),
            deliveryOption: $('input[name=delivery]:checked').val(), catalogVersion: catalog.catalogVersion, holdId: holdId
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

    $.getJSON('/images/base/geometry.json').done(function (g) { geometry = g; if (quote) { render(); } });
    load();
    setInterval(countdown, 1000);
    setInterval(refresh, 10000);   // 発送の目安を更新する
}());
