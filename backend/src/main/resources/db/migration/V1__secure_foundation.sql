-- Runtime grants for future objects must be explicit.
REVOKE ALL ON SCHEMA foundation FROM PUBLIC;
ALTER DEFAULT PRIVILEGES IN SCHEMA foundation REVOKE EXECUTE ON FUNCTIONS FROM PUBLIC;
