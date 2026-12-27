alter table photos add column object_key varchar(160) unique;
alter table photos alter column content drop not null;
alter table photos add constraint photo_location check
 ((object_key is null and content is not null) or (object_key is not null and content is null));
