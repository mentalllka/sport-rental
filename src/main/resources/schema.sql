CREATE TABLE IF NOT EXISTS staff (
 id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
 login varchar(40) NOT NULL UNIQUE, password_hash varchar(100) NOT NULL,
 role varchar(12) NOT NULL CHECK (role IN ('PENDING','OPERATOR','ADMIN'))
);
CREATE TABLE IF NOT EXISTS category (
 id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY, name varchar(120) NOT NULL UNIQUE
);
CREATE TABLE IF NOT EXISTS tariff (
 id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY, name varchar(120) NOT NULL UNIQUE,
 rate numeric(10,2) NOT NULL CHECK (rate > 0), deposit numeric(10,2) NOT NULL CHECK (deposit >= 0)
);
CREATE TABLE IF NOT EXISTS model (
 id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY, name varchar(120) NOT NULL,
 category_id bigint NOT NULL REFERENCES category, tariff_id bigint NOT NULL REFERENCES tariff,
 UNIQUE(category_id,name)
);
CREATE TABLE IF NOT EXISTS inventory (
 id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY, code varchar(120) NOT NULL UNIQUE,
 model_id bigint NOT NULL REFERENCES model,
 condition varchar(12) NOT NULL CHECK (condition IN ('READY','REPAIR'))
);
CREATE TABLE IF NOT EXISTS customer (
 id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY, name varchar(120) NOT NULL, phone varchar(30) NOT NULL
);
CREATE TABLE IF NOT EXISTS rental (
 id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY, customer_id bigint NOT NULL REFERENCES customer,
 staff_id bigint NOT NULL REFERENCES staff, issued_at timestamptz NOT NULL, due_at timestamptz NOT NULL,
 CHECK(due_at > issued_at)
);
CREATE TABLE IF NOT EXISTS rental_line (
 id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY, rental_id bigint NOT NULL REFERENCES rental,
 item_id bigint NOT NULL REFERENCES inventory, rate numeric(10,2) NOT NULL CHECK(rate > 0),
 deposit numeric(10,2) NOT NULL CHECK(deposit >= 0), returned_at timestamptz, cost numeric(16,2),
 CHECK((returned_at IS NULL AND cost IS NULL) OR (returned_at IS NOT NULL AND cost IS NOT NULL AND cost >= 0))
);
CREATE UNIQUE INDEX IF NOT EXISTS one_open_line ON rental_line(item_id) WHERE returned_at IS NULL;
