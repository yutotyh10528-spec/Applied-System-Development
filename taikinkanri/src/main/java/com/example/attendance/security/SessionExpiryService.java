package com.example.attendance.security;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.security.core.session.SessionInformation;
import org.springframework.security.core.session.SessionRegistry;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/**
 * 権限変更・削除・パスワード設定の確定後に、対象ユーザーの全セッションを失効する（S-14、F-07・F-08）。
 * 失効したセッションは次のアクセスで /login?expired（JSON は 401）になる。
 */
@Service
public class SessionExpiryService {

    private static final Logger log = LoggerFactory.getLogger(SessionExpiryService.class);

    private final SessionRegistry sessionRegistry;

    public SessionExpiryService(SessionRegistry sessionRegistry) {
        this.sessionRegistry = sessionRegistry;
    }

    /** トランザクション中ならコミット後に、そうでなければすぐに失効する。 */
    public void expireAfterCommit(long userId) {
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    expireNow(userId);
                }
            });
        } else {
            expireNow(userId);
        }
    }

    /** 対象ユーザーのセッションをすぐに失効する。 */
    public int expireNow(long userId) {
        int count = 0;
        for (Object principal : sessionRegistry.getAllPrincipals()) {
            if (principal instanceof LoginUser user && user.getUserId() == userId) {
                for (SessionInformation info : sessionRegistry.getAllSessions(principal, false)) {
                    info.expireNow();
                    count++;
                }
            }
        }
        if (count > 0) {
            log.info("セッションを失効 対象ユーザーID={} 件数={}", userId, count);
        }
        return count;
    }
}
