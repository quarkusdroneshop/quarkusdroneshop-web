/* 会場の画面 */
(function () {
    var url = document.getElementById('board').dataset.publicUrl || location.origin + '/audience';
    document.getElementById('url').textContent = url;

    function refresh() {
        fetch('/audience/orders').then(function (r) { return r.json(); }).then(function (s) {
            document.getElementById('open_state').textContent = s.open
                ? '受付中です。注文は ' + s.orders.length + ' 件です。' : '受付は終了しています。';
            var body = document.getElementById('orders');
            body.textContent = '';
            s.orders.forEach(function (o) {
                var row = document.createElement('tr');
                [o.nickname, o.menu, Audience.label(o.update), Audience.due(o.update)].forEach(function (text) {
                    var cell = document.createElement('td');
                    cell.textContent = text;
                    row.appendChild(cell);
                });
                body.appendChild(row);
            });
        });
    }

    var open = false;
    document.querySelectorAll('#admin button').forEach(function (b) {
        b.addEventListener('click', function () { open = b.dataset.open === 'true'; });
    });
    document.getElementById('admin').addEventListener('submit', function (event) {
        event.preventDefault();
        fetch('/audience/admin/open', {
            method: 'POST',
            headers: { 'Content-Type': 'application/json', 'X-Admin-Token': document.getElementById('token').value },
            body: JSON.stringify({ open: open })
        }).then(function (r) {
            return r.json().then(function (body) {
                document.getElementById('admin_result').textContent = r.ok ? '変更しました。' : body.message;
                refresh();
            });
        });
    });

    refresh();
    setInterval(refresh, 2000);
}());
