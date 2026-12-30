-- Удаляем только старые ссылки. Названия, порядок и скрытые рекомендации сохраняются.
UPDATE settings SET payload = jsonb_set(payload::jsonb, '{offers}', (
  SELECT jsonb_agg(offer - 'url' ORDER BY pos)
  FROM jsonb_array_elements(payload::jsonb->'offers') WITH ORDINALITY AS entries(offer, pos)
))::text WHERE payload IS NOT NULL AND jsonb_array_length(payload::jsonb->'offers') > 0;
