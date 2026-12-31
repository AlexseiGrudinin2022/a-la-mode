-- Диспетчер читает возраст самой старой записи даже при отсутствии готовых сообщений.
CREATE INDEX outbox_created ON outbox(created);
