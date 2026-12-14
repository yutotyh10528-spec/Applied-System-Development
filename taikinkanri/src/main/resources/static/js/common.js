/*
 * 全画面共通の処理
 *  - H-02 メッセージ領域への表示
 *  - H-03 送信中のボタン無効化・「処理中…」・3秒/10秒の案内（二重送信の防止）
 *  - AJAX の CSRF ヘッダー（X-CSRF-TOKEN）
 *  - ログアウト後に「戻る」で前の画面を出さない（T-60）
 */
(function () {
    'use strict';

    var MSG = {
        network: '通信に失敗しました。再度お試しください',
        slow: '応答に時間がかかっています。画面を再読込して状態を確認してください',
        timeout: '通信がタイムアウトしました。画面を再読込して結果を確認してください'
    };
    var SLOW_MS = 3000;
    var TIMEOUT_MS = 10000;

    function csrf() {
        var token = document.querySelector('meta[name="_csrf"]');
        var header = document.querySelector('meta[name="_csrf_header"]');
        if (!token || !header || !token.content) {
            return null;
        }
        return { header: header.content, token: token.content };
    }

    /** H-02: メッセージを表示する（type: ok / err / info）。 */
    function showMessage(type, text) {
        var box = document.getElementById('messages');
        if (!box) {
            return;
        }
        box.textContent = '';
        if (!text) {
            return;
        }
        var div = document.createElement('div');
        div.className = 'msg ' + (type === 'ok' ? 'msg-ok' : type === 'info' ? 'msg-info' : 'msg-err');
        div.textContent = text;
        box.appendChild(div);
    }

    /**
     * JSON API を呼ぶ。3秒を超えたら onSlow、10秒で打ち切る（再送はしない）。
     * 戻り値: { ok, status, data, timeout }（通信エラーは status=0）
     */
    function request(url, options) {
        options = options || {};
        var method = (options.method || 'GET').toUpperCase();
        var headers = { 'Accept': 'application/json' };
        var token = csrf();
        if (method !== 'GET' && token) {
            headers[token.header] = token.token;
        }
        var body;
        if (options.body !== undefined) {
            body = JSON.stringify(options.body);
            headers['Content-Type'] = 'application/json';
        }
        var controller = new AbortController();
        var slowTimer = setTimeout(function () {
            if (options.onSlow) {
                options.onSlow();
            }
        }, SLOW_MS);
        var timeoutTimer = setTimeout(function () {
            controller.abort();
        }, TIMEOUT_MS);
        return fetch(url, {
            method: method,
            headers: headers,
            body: body,
            credentials: 'same-origin',
            signal: controller.signal
        }).then(function (res) {
            var type = res.headers.get('Content-Type') || '';
            if (type.indexOf('application/json') >= 0) {
                return res.json().then(function (data) {
                    return { ok: res.ok, status: res.status, data: data };
                }, function () {
                    return { ok: res.ok, status: res.status, data: null };
                });
            }
            return { ok: res.ok, status: res.status, data: null };
        }, function (err) {
            return { ok: false, status: 0, data: null, timeout: !!(err && err.name === 'AbortError') };
        }).finally(function () {
            clearTimeout(slowTimer);
            clearTimeout(timeoutTimer);
        });
    }

    /** H-03: フォームの送信中はボタンを無効化して「処理中…」を表示する。 */
    document.addEventListener('submit', function (ev) {
        var form = ev.target;
        if (!(form instanceof HTMLFormElement) || !form.classList.contains('js-processing') || ev.defaultPrevented) {
            return;
        }
        if (form.dataset.submitting === 'true') {
            ev.preventDefault();
            return;
        }
        form.dataset.submitting = 'true';
        // ボタンの無効化は送信が始まった後に行う（同じイベントの中で無効にすると送信されない環境がある）
        setTimeout(function () {
            form.querySelectorAll('button[type="submit"]').forEach(function (b) {
                b.textContent = '処理中…';
                b.disabled = true;
            });
        }, 0);
        setTimeout(function () { showMessage('info', MSG.slow); }, SLOW_MS);
        setTimeout(function () { showMessage('err', MSG.timeout); }, TIMEOUT_MS);
    });

    /** 絞り込み（月・日付・部署・名前行）は選んだらすぐ表示する。 */
    document.addEventListener('change', function (ev) {
        var el = ev.target;
        if (el && el.classList && el.classList.contains('js-autosubmit') && el.form) {
            if (el.type === 'date' || el.type === 'month') {
                if (!el.value || (el.max && el.value > el.max)) {
                    return;
                }
            }
            el.form.submit();
        }
    });

    /** 「戻る」でキャッシュの画面が表示されたら読み込み直す（ログアウト後に前の画面を出さない）。 */
    window.addEventListener('pageshow', function (ev) {
        if (ev.persisted) {
            window.location.reload();
        }
    });

    window.Common = { MSG: MSG, csrf: csrf, showMessage: showMessage, request: request };
})();
