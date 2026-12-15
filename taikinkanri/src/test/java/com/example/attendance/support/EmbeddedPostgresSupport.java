package com.example.attendance.support;

import io.zonky.test.db.postgres.embedded.EmbeddedPostgres;
import java.io.IOException;
import java.io.UncheckedIOException;

/**
 * テスト用の組み込み PostgreSQL（17）。JVM ごとに1つ起動し、終了時に止める。
 * Docker やインストール済みの PostgreSQL は使わない。
 */
public final class EmbeddedPostgresSupport {

    private static EmbeddedPostgres postgres;

    private EmbeddedPostgresSupport() {
    }

    public static synchronized String jdbcUrl() {
        if (postgres == null) {
            try {
                postgres = EmbeddedPostgres.builder()
                        .setServerConfig("timezone", "Asia/Tokyo")
                        .start();
            } catch (IOException e) {
                throw new UncheckedIOException("組み込み PostgreSQL を起動できません", e);
            }
            Runtime.getRuntime().addShutdownHook(new Thread(() -> {
                try {
                    postgres.close();
                } catch (IOException ignored) {
                    // 終了時のため無視する
                }
            }));
        }
        return postgres.getJdbcUrl("postgres", "postgres");
    }
}
