/* 発送の目安を、今からの時間で表す。短く見せないよう切り上げる */
function relativeDue(at, now) {
    var seconds = (at - (now === undefined ? Date.now() : now)) / 1000;
    if (seconds < 1) { return 'まもなく'; }
    if (seconds < 60) { return '約' + Math.ceil(seconds) + '秒後'; }
    if (seconds <= 59 * 60) { return '約' + Math.ceil(seconds / 60) + '分後'; }
    if (seconds <= 23 * 3600) { return '約' + Math.ceil(seconds / 3600) + '時間後'; }
    return '約' + Math.ceil(seconds / 86400) + '日後';
}
if (typeof module !== 'undefined') { module.exports = relativeDue; }
