/*
 * 社員ごとの詳細勤怠管理表（SCR-010）と勤怠編集ダイアログ（SCR-013）
 *  - 時間をクリックするとダイアログを開く（X-01〜X-07）
 *  - 休憩の行の追加・削除（X-03）
 *  - 保存は PUT /api/admin/attendances/{id}（version 付き、API-19）
 */
(function () {
    'use strict';

    var root = document.getElementById('admin-detail');
    if (!root || !window.Common) {
        return;
    }
    var C = window.Common;
    var apiBase = root.dataset.apiBase;       // 例: /api/admin/attendances/
    var username = root.dataset.username;
    var dialog = document.getElementById('editDialog');
    var form = document.getElementById('editForm');
    var target = document.getElementById('editTarget');
    var error = document.getElementById('editError');
    var clockIn = document.getElementById('editClockIn');
    var clockOut = document.getElementById('editClockOut');
    var locationSelect = document.getElementById('editLocation');
    var rows = document.getElementById('breakRows');
    var addBreak = document.getElementById('addBreak');
    var save = document.getElementById('editSave');
    var cancel = document.getElementById('editCancel');
    var template = document.getElementById('breakRowTemplate');
    var current = null;

    function showError(message) {
        error.textContent = message;
        error.hidden = !message;
    }

    function renumber() {
        rows.querySelectorAll('.break-row').forEach(function (row, i) {
            row.querySelector('.break-no').textContent = '休憩' + (i + 1);
        });
    }

    function addRow(start, end) {
        var node = template.content.firstElementChild.cloneNode(true);
        node.querySelector('.break-start').value = start || '';
        node.querySelector('.break-end').value = end || '';
        node.querySelector('.break-remove').addEventListener('click', function () {
            node.remove();
            renumber();
        });
        rows.appendChild(node);
        renumber();
    }

    function open(tr) {
        current = {
            id: tr.dataset.attendanceId,
            version: tr.dataset.version,
            workDate: tr.dataset.workDate
        };
        target.textContent = username + '（' + tr.dataset.dateLabel + '）';
        clockIn.value = tr.dataset.clockIn || '';
        clockOut.value = tr.dataset.clockOut || '';
        locationSelect.value = tr.dataset.location;
        rows.textContent = '';
        var breaks = [];
        try {
            breaks = JSON.parse(tr.dataset.breaks || '[]');
        } catch (e) {
            breaks = [];
        }
        breaks.forEach(function (b) {
            addRow(b.start, b.end);
        });
        showError('');
        save.disabled = false;
        save.textContent = '保存';
        dialog.showModal();
    }

    root.querySelectorAll('.js-edit').forEach(function (btn) {
        btn.addEventListener('click', function () {
            open(btn.closest('tr'));
        });
    });

    addBreak.addEventListener('click', function () {
        var d = current ? current.workDate : '';
        addRow(d ? d + 'T12:00:00' : '', d ? d + 'T13:00:00' : '');
    });

    cancel.addEventListener('click', function () {
        dialog.close();
    });

    /** datetime-local の値を ISO-8601（+09:00）にする。 */
    function iso(value) {
        if (!value) {
            return null;
        }
        if (value.length === 16) {
            value += ':00';
        }
        return value + '+09:00';
    }

    form.addEventListener('submit', function (ev) {
        ev.preventDefault();
        if (!current) {
            return;
        }
        if (!clockIn.value) {
            showError('出勤日時を入力してください');
            return;
        }
        var breaks = [];
        var rowNodes = rows.querySelectorAll('.break-row');
        for (var i = 0; i < rowNodes.length; i++) {
            var s = rowNodes[i].querySelector('.break-start').value;
            var e = rowNodes[i].querySelector('.break-end').value;
            if (!s && !e) {
                continue;
            }
            if (!s) {
                showError('休憩' + (i + 1) + 'の開始日時を入力してください');
                return;
            }
            breaks.push({ breakStartAt: iso(s), breakEndAt: iso(e) });
        }
        var body = {
            clockInAt: iso(clockIn.value),
            clockOutAt: iso(clockOut.value),
            workLocation: locationSelect.value,
            breaks: breaks,
            version: Number(current.version)
        };
        save.disabled = true;
        save.textContent = '処理中…';
        showError('');
        C.request(apiBase + encodeURIComponent(current.id), {
            method: 'PUT',
            body: body,
            onSlow: function () { showError(C.MSG.slow); }
        }).then(function (res) {
            if (res.ok) {
                var url = new URL(window.location.href);
                url.searchParams.set('attendanceUpdated', '1');
                window.location.href = url.toString();
                return;
            }
            save.disabled = false;
            save.textContent = '保存';
            if (res.status === 401) {
                window.location.reload();
                return;
            }
            if (res.status === 0) {
                showError(res.timeout ? C.MSG.timeout : C.MSG.network);
                return;
            }
            showError((res.data && res.data.message) || '保存できませんでした');
        });
    });
})();
