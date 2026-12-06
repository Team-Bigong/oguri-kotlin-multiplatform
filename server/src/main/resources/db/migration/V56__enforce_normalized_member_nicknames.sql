CREATE FUNCTION member_nickname_key(nickname text) RETURNS text
    LANGUAGE sql IMMUTABLE STRICT PARALLEL SAFE
    RETURN normalize(btrim(nickname, U&'\0009\000A\000B\000C\000D\0020\0085\00A0\1680\2000\2001\2002\2003\2004\2005\2006\2007\2008\2009\200A\2028\2029\202F\205F\3000'), NFC);

-- Keep existing display values, including legacy names that share a normalized key.
CREATE INDEX members_normalized_nickname_idx ON members (member_nickname_key(nickname) COLLATE "C");

CREATE FUNCTION enforce_member_nickname_key() RETURNS trigger
    LANGUAGE plpgsql AS $$
DECLARE
    nickname_key text := member_nickname_key(NEW.nickname);
BEGIN
    IF nickname_key IS NULL OR (TG_OP = 'UPDATE' AND NEW.nickname IS NOT DISTINCT FROM OLD.nickname) THEN
        RETURN NEW;
    END IF;

    -- Serialize claims for the same key across self-service, admin and registration.
    PERFORM pg_advisory_xact_lock(hashtextextended(nickname_key, 0));
    IF EXISTS (
        SELECT 1 FROM members
        WHERE member_nickname_key(nickname) COLLATE "C" = nickname_key COLLATE "C"
          AND id <> NEW.id
    ) THEN
        RAISE unique_violation USING
            MESSAGE = 'duplicate key value violates unique constraint "members_normalized_nickname"',
            CONSTRAINT = 'members_normalized_nickname';
    END IF;
    RETURN NEW;
END;
$$;

CREATE TRIGGER members_enforce_normalized_nickname
    BEFORE INSERT OR UPDATE OF nickname ON members
    FOR EACH ROW EXECUTE FUNCTION enforce_member_nickname_key();
