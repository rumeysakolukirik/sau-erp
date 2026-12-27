-- Sprint 33: zamanlanmış görev kilitleri (ShedLock). Birden çok uygulama kopyası çalışırken görevi yalnızca biri yapar.
-- Zamanlar UTC'dir ve veritabanının saatiyle yazılır; kopyaların saat farkı kilidi etkilemez.
CREATE TABLE shedlock (
    name       VARCHAR(64)  PRIMARY KEY,
    lock_until TIMESTAMP    NOT NULL,
    locked_at  TIMESTAMP    NOT NULL,
    locked_by  VARCHAR(255) NOT NULL
);
