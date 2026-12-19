-- Runs once, on an empty data directory (docker compose down -v to re-run).
-- The app's own login and database come from POSTGRES_USER / POSTGRES_DB in compose.yml (Spring Boot's docker compose
-- support reads them); SpiceDB and Keycloak get their own login and database here.
CREATE USER spicedb WITH ENCRYPTED PASSWORD 'spicedb123';
CREATE DATABASE spicedb OWNER spicedb;
CREATE USER keycloak WITH ENCRYPTED PASSWORD 'keycloak123';
CREATE DATABASE keycloak OWNER keycloak;
