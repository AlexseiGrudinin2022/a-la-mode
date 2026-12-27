-- Сохраняем состав образов при обновлении справочника событий.
UPDATE looks SET occasion = 'PARTY'
WHERE occasion NOT IN ('CAFE', 'CONCERT', 'WALK', 'OFFICE', 'DATE', 'PARTY');

-- Сохраняем названия и порядок настроенных событий. Хотя бы одно должно быть доступно.
WITH catalog AS (
    SELECT s.id, jsonb_agg(e.item ORDER BY e.position) AS events,
           bool_or((e.item ->> 'enabled')::boolean) AS active
    FROM app_settings s
    CROSS JOIN LATERAL jsonb_array_elements(s.payload::jsonb -> 'events')
        WITH ORDINALITY AS e(item, position)
    WHERE e.item ->> 'id' IN ('CAFE', 'CONCERT', 'WALK', 'OFFICE', 'DATE', 'PARTY')
    GROUP BY s.id
)
UPDATE app_settings s
SET payload = jsonb_set(s.payload::jsonb, '{events}',
        CASE WHEN c.active THEN c.events
             ELSE jsonb_set(c.events, '{0,enabled}', 'true'::jsonb) END)::text,
    revision = revision + 1
FROM catalog c
WHERE s.id = c.id AND s.payload::jsonb -> 'events' IS DISTINCT FROM c.events;
