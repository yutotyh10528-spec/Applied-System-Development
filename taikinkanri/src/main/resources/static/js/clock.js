/*
 * 打刻画面（SCR-004・SCR-008）
 *  - A-02 時計: サーバー時刻を起点に1秒ごとに更新
 *  - A-04〜A-07 打刻: API-07〜10。状態に応じてボタンを有効・無効にする
 *  - A-03 勤務地: 未出勤は画面上の選択、出勤後は API-11 で当日の勤務地を変更
 *  - A-08 状態: 起動時・操作後・60秒ごとに API-06 を呼ぶ
 *  - A-09/A-13 警告と確認（API-12）、A-12 通知音の有効化（F-10）
 */
(function () {
    'use strict';

    var root = document.getElementById('clock-page');
    if (!root || !window.Common) {
        return;
    }
    var C = window.Common;
    var apiBase = root.dataset.apiBase;           // 例: /api
    var statusUrl = root.dataset.statusUrl;       // 例: /api/attendance/status
    var alertText = root.dataset.alertMessage;
    var offset = Number(root.dataset.serverTime) - Date.now();
    var POLL_MS = 60000;
    var LABELS = { NOT_STARTED: '未出勤', WORKING: '勤務中', BREAKING: '休憩中', FINISHED: '退勤済' };
    var MESSAGES = {
        'clock-in': '出勤を記録しました',
        'clock-out': '退勤を記録しました',
        'break-start': '休憩を開始しました',
        'break-end': '休憩を終了しました'
    };

    var el = {
        clock: document.getElementById('clock'),
        state: document.getElementById('stateLabel'),
        clockIn: document.getElementById('clockInInfo'),
        location: document.getElementById('workLocation'),
        alertBox: document.getElementById('alertBox'),
        alertText: document.getElementById('alertText'),
        ack: document.getElementById('ackButton'),
        processing: document.getElementById('processing'),
        enableSound: document.getElementById('enableSound'),
        alarm: document.getElementById('alarm'),
        buttons: Array.prototype.slice.call(root.querySelectorAll('[data-action]'))
    };

    var state = {
        state: root.dataset.state || 'NOT_STARTED',
        workDate: root.dataset.workDate || null,
        workLocation: el.location.value,
        alertVoice: root.dataset.alert === 'true'
    };
    var busy = false;
    var soundEnabled = false;
    var loginUrl = (statusUrl || '/api/attendance/status').replace(/\/api\/attendance\/status$/, '') + '/login?expired';

    // ---- A-02 時計（JST） ----
    var timeFmt = new Intl.DateTimeFormat('ja-JP', {
        timeZone: 'Asia/Tokyo', hour: '2-digit', minute: '2-digit', second: '2-digit', hour12: false
    });
    var hmFmt = new Intl.DateTimeFormat('ja-JP', { timeZone: 'Asia/Tokyo', hour: '2-digit', minute: '2-digit', hour12: false });
    var dateFmt = new Intl.DateTimeFormat('en-CA', { timeZone: 'Asia/Tokyo', year: 'numeric', month: '2-digit', day: '2-digit' });
    var weekdayFmt = new Intl.DateTimeFormat('ja-JP', { timeZone: 'Asia/Tokyo', weekday: 'short' });

    function serverNow() {
        return new Date(Date.now() + offset);
    }

    function todayJst() {
        return dateFmt.format(serverNow());
    }

    function tick() {
        el.clock.textContent = timeFmt.format(serverNow());
    }

    tick();
    setTimeout(function () {
        tick();
        setInterval(tick, 1000);
    }, 1000 - (serverNow().getTime() % 1000));

    /** 前日以前の勤務（退勤忘れ）か。 */
    function isPreviousDayShift(status) {
        return !!status.workDate && status.workDate !== todayJst();
    }

    /** 出勤の表示。前日以前の勤務は日付も付ける（例: 出勤 11月19日（木）08:51）。 */
    function clockInText(status) {
        if (!status.clockInAt) {
            return '';
        }
        var at = new Date(status.clockInAt);
        var time = hmFmt.format(at);
        if (isPreviousDayShift(status)) {
            var p = status.workDate.split('-');
            return '出勤 ' + Number(p[1]) + '月' + Number(p[2]) + '日（' + weekdayFmt.format(at) + '）' + time;
        }
        return '出勤 ' + time;
    }

    // ---- 表示の更新 ----
    function render() {
        var s = state.state;
        el.state.textContent = LABELS[s] || LABELS.NOT_STARTED;
        el.state.className = 'state state-' + s;
        el.buttons.forEach(function (b) {
            var a = b.dataset.action;
            var enabled = (a === 'clock-in' && s === 'NOT_STARTED')
                || (a === 'clock-out' && s === 'WORKING')
                || (a === 'break-start' && s === 'WORKING')
                || (a === 'break-end' && s === 'BREAKING');
            b.disabled = busy || !enabled;
        });
        var editable = s === 'NOT_STARTED' || state.workDate === todayJst();
        el.location.disabled = busy || !editable;
        el.processing.hidden = !busy;
    }

    function apply(status) {
        state = {
            state: status.state,
            workDate: status.workDate,
            workLocation: status.workLocation,
            alertVoice: !!status.alertVoice
        };
        el.clockIn.textContent = clockInText(status);
        el.clockIn.classList.toggle('previous-day', isPreviousDayShift(status));
        if (status.workLocation) {
            el.location.value = status.workLocation;
        }
        if (state.alertVoice) {
            el.alertText.textContent = alertText;
            el.alertBox.hidden = false;
            playAlarm();
        } else {
            el.alertBox.hidden = true;
            stopAlarm();
        }
        render();
    }

    function setBusy(value) {
        busy = value;
        render();
    }

    /** 応答の共通処理（E-AUTH-003 はログイン画面へ、通信エラーは状態を取り直す）。 */
    function handleFailure(res) {
        if (res.status === 401) {
            window.location.href = loginUrl;
            return;
        }
        if (res.status === 0) {
            C.showMessage('err', res.timeout ? C.MSG.timeout : C.MSG.network);
        } else if (res.status === 403) {
            C.showMessage('err', (res.data && res.data.message) || 'この操作を行う権限がありません。画面を再読込してください');
        } else {
            C.showMessage('err', (res.data && res.data.message) || C.MSG.network);
        }
        refresh();
    }

    // ---- A-08 状態の取得（起動時・操作後・60秒ごと） ----
    function refresh() {
        return C.request(statusUrl).then(function (res) {
            if (res.ok && res.data) {
                apply(res.data);
            } else if (res.status === 401) {
                window.location.href = loginUrl;
            }
        });
    }

    // ---- A-04〜A-07 打刻 ----
    function punch(action) {
        if (busy) {
            return;
        }
        setBusy(true);
        var options = {
            method: 'POST',
            onSlow: function () { C.showMessage('info', C.MSG.slow); }
        };
        if (action === 'clock-in') {
            options.body = { workLocation: el.location.value };
        }
        C.request(apiBase + '/attendance/' + action, options).then(function (res) {
            setBusy(false);
            if (res.ok && res.data) {
                apply(res.data);
                C.showMessage('ok', res.data.message || MESSAGES[action]);
            } else {
                handleFailure(res);
            }
        });
    }

    el.buttons.forEach(function (b) {
        b.addEventListener('click', function () {
            punch(b.dataset.action);
        });
    });

    // ---- A-03 勤務地 ----
    el.location.addEventListener('change', function () {
        if (state.state === 'NOT_STARTED') {
            return; // 未出勤: 画面上の選択として保持し、出勤時に送る
        }
        var previous = state.workLocation;
        setBusy(true);
        C.request(apiBase + '/attendance/location', {
            method: 'POST',
            body: { workLocation: el.location.value },
            onSlow: function () { C.showMessage('info', C.MSG.slow); }
        }).then(function (res) {
            setBusy(false);
            if (res.ok && res.data) {
                apply(res.data);
                C.showMessage('ok', res.data.message || '勤務地を変更しました');
            } else {
                if (previous) {
                    el.location.value = previous;
                }
                handleFailure(res);
            }
        });
    });

    // ---- A-12 通知音の有効化（利用者の操作の後でないと音声を再生できない） ----
    function markSoundEnabled() {
        soundEnabled = true;
        el.enableSound.hidden = true;
        var note = el.enableSound.nextElementSibling;
        if (note) {
            note.hidden = true;
        }
        C.showMessage('ok', '通知音を有効にしました');
        if (state.alertVoice) {
            playAlarm();
        }
    }

    el.enableSound.addEventListener('click', function () {
        var a = el.alarm;
        a.muted = true;
        var p = a.play();
        if (p && typeof p.then === 'function') {
            p.then(function () {
                a.pause();
                a.currentTime = 0;
                a.muted = false;
                markSoundEnabled();
            }, function () {
                a.muted = false;
                markSoundEnabled();
            });
        } else {
            a.pause();
            a.muted = false;
            markSoundEnabled();
        }
    });

    function playAlarm() {
        if (!soundEnabled) {
            return; // 有効化の前は警告のみ表示
        }
        var a = el.alarm;
        if (!a.paused) {
            return;
        }
        a.currentTime = 0;
        var p = a.play();
        if (p && typeof p.catch === 'function') {
            p.catch(function () { /* 再生に失敗: 警告のみ表示 */ });
        }
    }

    function stopAlarm() {
        var a = el.alarm;
        a.pause();
        try {
            a.currentTime = 0;
        } catch (e) {
            // 読み込み前は無視する
        }
    }

    // ---- A-13 確認（API-12） ----
    el.ack.addEventListener('click', function () {
        el.ack.disabled = true;
        C.request(apiBase + '/alerts/ack', { method: 'POST' }).then(function (res) {
            el.ack.disabled = false;
            if (res.ok || res.status === 204) {
                state.alertVoice = false;
                el.alertBox.hidden = true;
                stopAlarm();
                C.showMessage('ok', '警告を確認しました');
            } else if (res.status === 401) {
                window.location.href = loginUrl;
            } else {
                C.showMessage('err', '通信に失敗しました。もう一度押してください');
            }
        });
    });

    // 起動時の表示と定期取得
    if (state.alertVoice) {
        el.alertBox.hidden = false;
    }
    render();
    refresh();
    setInterval(refresh, POLL_MS);
    document.addEventListener('visibilitychange', function () {
        if (document.visibilityState === 'visible') {
            refresh();
        }
    });
})();
