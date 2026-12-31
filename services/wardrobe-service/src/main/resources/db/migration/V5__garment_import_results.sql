-- Пакетный повтор ищет результат по владельцу и операции в порядке выдачи идентификаторов.
CREATE INDEX garments_import_results ON garments(operation, owner_id, id)
    WHERE operation IS NOT NULL;
