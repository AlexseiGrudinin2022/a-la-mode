ALTER TABLE purchases ADD COLUMN style text NOT NULL DEFAULT '', ADD COLUMN air text NOT NULL DEFAULT '';

CREATE TABLE market_cache(
  source text NOT NULL, query text NOT NULL, payload text NOT NULL,
  checked_at timestamptz NOT NULL DEFAULT now(),
  expires_at timestamptz NOT NULL,
  PRIMARY KEY(source,query)
);
CREATE INDEX market_expiration ON market_cache(expires_at);

CREATE TABLE market_usage (
  source text NOT NULL, day date NOT NULL, requests integer NOT NULL,
  PRIMARY KEY(source,day)
);
