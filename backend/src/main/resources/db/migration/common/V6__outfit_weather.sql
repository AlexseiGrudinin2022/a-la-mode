ALTER TABLE looks ADD COLUMN season varchar(12);
ALTER TABLE looks ADD COLUMN temperature integer CHECK (temperature BETWEEN -90 AND 60);
