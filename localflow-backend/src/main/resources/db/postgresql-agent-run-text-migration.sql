-- Hibernate @Lob mapped String fields to PostgreSQL OID large objects.
-- Convert existing values before JPA validates the new TEXT mappings.
-- The type check makes this script safe to run on every production startup.
DO $migration$
DECLARE
    target_column text;
BEGIN
    IF to_regclass('agent_runs') IS NULL THEN
        RETURN;
    END IF;

    FOREACH target_column IN ARRAY ARRAY[
        'decomposition_json',
        'decision_json',
        'plan_json',
        'changes_json',
        'input_snapshot_json',
        'result_message',
        'application_result_json',
        'task_executions_json',
        'plan_revisions_json',
        'validation_results_json',
        'usage_summary_json'
    ]
    LOOP
        IF EXISTS (
            SELECT 1
            FROM information_schema.columns AS c
            WHERE c.table_schema = current_schema()
              AND c.table_name = 'agent_runs'
              AND c.column_name = target_column
              AND c.udt_name = 'oid'
        ) THEN
            EXECUTE format(
                'ALTER TABLE agent_runs ALTER COLUMN %1$I TYPE text '
                'USING CASE WHEN %1$I IS NULL THEN NULL '
                'ELSE convert_from(lo_get(%1$I), ''UTF8'') END',
                target_column
            );
        END IF;
    END LOOP;
END
$migration$^^^
