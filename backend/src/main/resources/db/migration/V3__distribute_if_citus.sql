DO $$
    BEGIN
        IF EXISTS (SELECT 1 FROM pg_extension WHERE extname = 'citus') THEN
            PERFORM create_distributed_table('url_mappings', 'bucket');
        END IF;
    END $$;