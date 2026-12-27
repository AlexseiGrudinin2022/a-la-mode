alter table garments add column presentation varchar(16) not null default 'PHOTO'
  check (presentation in ('PHOTO','AUTO','ZIP','PULLOVER','CREW','TEE'));

-- Enable the new view for existing hoodies without changing any photo objects.
update garments set presentation='AUTO' where kind='HOODIE' and not demo;
