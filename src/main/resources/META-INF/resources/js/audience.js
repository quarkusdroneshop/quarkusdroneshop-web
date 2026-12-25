/* 観客の注文ページ */
(function () {
    var message = document.getElementById('message');
    var menus = document.getElementById('menus');
    var sending = false;

    function showMine(mine) {
        menus.textContent = '';
        document.getElementById('mine').hidden = false;
        document.getElementById('nickname').textContent = mine.nickname;
        document.getElementById('menu_name').textContent = mine.menu;
        document.getElementById('stage').textContent = Audience.label(mine.update);
        var due = Audience.due(mine.update);
        document.getElementById('due').textContent = due ? '発送の目安 ' + due : '';
        message.textContent = 'ご注文を受け付けました。';
    }

    function order(id) {
        if (sending) { return; }
        sending = true;
        fetch('/audience/order', {
            method: 'POST', headers: { 'Content-Type': 'application/json' }, body: JSON.stringify({ menu: id })
        }).then(function (r) {
            return r.json().then(function (body) {
                if (r.ok) { showMine(body); } else { message.textContent = body.message; }
            });
        }).catch(function () {
            message.textContent = '注文を送信できませんでした。';
        }).finally(function () { sending = false; });
    }

    function refresh() {
        fetch('/audience/state').then(function (r) { return r.json(); }).then(function (s) {
            if (s.mine) { showMine(s.mine); return; }
            document.getElementById('mine').hidden = true;
            menus.textContent = '';
            message.textContent = s.open ? '構成を選んで注文してください。' : '受付の開始をお待ちください。';
            if (!s.open) { return; }
            s.menus.forEach(function (m) {
                var button = document.createElement('button');
                button.type = 'button';
                button.textContent = m.label + ' ' + m.base + ' $' + Number(m.price).toFixed(2);
                button.disabled = !m.available;
                button.addEventListener('click', function () { order(m.id); });
                menus.appendChild(button);
            });
        }).catch(function () { message.textContent = '接続できません。再読み込みしてください。'; });
    }

    refresh();
    setInterval(refresh, 2000);
}());
