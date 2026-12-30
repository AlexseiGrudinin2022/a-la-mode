CREATE TABLE outbox(
 id uuid PRIMARY KEY, target text NOT NULL, aggregate bigint NOT NULL, version bigint NOT NULL,
 created timestamptz NOT NULL DEFAULT now(), payload text NOT NULL,
 due timestamptz NOT NULL DEFAULT now(), lease uuid, attempts int NOT NULL DEFAULT 0,
 dead boolean NOT NULL DEFAULT false, UNIQUE(target,aggregate,version)
);
CREATE INDEX ready_events ON outbox(due) WHERE NOT dead;
CREATE TABLE inbox(
 source text NOT NULL, id uuid NOT NULL, aggregate bigint NOT NULL,version bigint NOT NULL,
 received timestamptz NOT NULL DEFAULT now(),PRIMARY KEY(source,id), UNIQUE(source,aggregate,version)
);
