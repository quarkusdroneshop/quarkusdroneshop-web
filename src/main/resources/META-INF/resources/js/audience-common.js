/* 観客ページと会場画面で共通の表示 */
var Audience = (function () {
    var PROCESS = { RETRIEVE: '出庫中', TRANSPORT: '搬送中', PROCESS: '加工中', SORT: '仕分け中' };
    function stage(u) {
        if (!u) { return '受付済み'; }
        if (u.status === 'CANCELLED') { return '取消'; }
        if (u.stage === 'DELIVERED') { return '配送完了'; }
        if (u.status === 'FULFILLED') { return '完成'; }
        if (u.lineState === 'IN_PRODUCTION') { return PROCESS[u.process] || '製造中'; }
        if (u.lineState === 'REWORK') { return '作り直し中'; }
        return u.lineState === 'PLANNED' ? '納期確定' : '受付済み';
    }
    function due(u) {
        if (!u || !u.dueAt || u.status !== 'IN_PROGRESS') { return ''; }
        return new Date(u.dueAt).toLocaleTimeString() + ' ごろ';
    }
    function label(u) { return stage(u) + (u && u.simulated ? ' (模擬製造)' : ''); }
    return { label: label, due: due };
}());
