/*
 * 社員全員勤怠管理表（SCR-009）
 *  - SA-05/SA-09 削除: 確認ダイアログ。自分自身・最後の管理者はダイアログを開かずメッセージを表示
 *  - SA-04 60秒ごとの自動更新（ページ・絞り込みを維持。入力中・ダイアログ表示中は更新しない）
 */
(function () {
    'use strict';

    var root = document.getElementById('admin-list');
    if (!root || !window.Common) {
        return;
    }
    var C = window.Common;
    var dialog = document.getElementById('deleteDialog');
    var form = document.getElementById('deleteForm');
    var text = document.getElementById('deleteDialogText');
    var version = document.getElementById('deleteVersion');
    var cancel = document.getElementById('deleteCancel');
    var base = form.getAttribute('action').replace(/0\/delete$/, '');   // 例: /admin/users/

    root.querySelectorAll('.js-delete').forEach(function (btn) {
        btn.addEventListener('click', function () {
            var blocked = btn.dataset.blocked;
            if (blocked) {
                C.showMessage('err', blocked);
                return;
            }
            form.setAttribute('action', base + encodeURIComponent(btn.dataset.userId) + '/delete');
            version.value = btn.dataset.version || '';
            text.textContent = '「' + btn.dataset.username + '」を削除します。よろしいですか？';
            if (typeof dialog.showModal === 'function') {
                dialog.showModal();
            } else if (window.confirm(text.textContent)) {
                form.submit();
            }
        });
    });

    cancel.addEventListener('click', function () {
        dialog.close();
    });

    var seconds = Number(root.dataset.autoRefresh || 0);
    if (seconds > 0) {
        setInterval(function () {
            if (dialog.open || form.dataset.submitting === 'true') {
                return;
            }
            var active = document.activeElement;
            if (active && active.matches && active.matches('input, select, textarea')) {
                return;
            }
            window.location.reload();
        }, seconds * 1000);
    }
})();
