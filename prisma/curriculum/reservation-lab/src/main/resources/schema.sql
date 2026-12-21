CREATE TABLE IF NOT EXISTS books (
    id bigint PRIMARY KEY,
    available integer NOT NULL CHECK (available >= 0)
);
CREATE TABLE IF NOT EXISTS reservations (
    id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    reader text NOT NULL,
    request_key uuid NOT NULL,
    book_id bigint NOT NULL REFERENCES books(id),
    created_at timestamptz NOT NULL DEFAULT now(),
    UNIQUE (reader, request_key)
);
CREATE TABLE IF NOT EXISTS outbox (
    reservation_id bigint PRIMARY KEY REFERENCES reservations(id),
    published_at timestamptz
);
INSERT INTO books VALUES (10,1),(20,2),(30,0) ON CONFLICT DO NOTHING;
