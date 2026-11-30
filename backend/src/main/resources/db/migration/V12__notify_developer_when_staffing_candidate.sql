ALTER TABLE tb_sl_tent_mail_outbox
    DROP CONSTRAINT tb_sl_tent_mail_outbox_event_type_check,
    ADD CONSTRAINT tb_sl_tent_mail_outbox_event_type_check
        CHECK (event_type IN ('ASSIGNED', 'RELEASED', 'PROBABILITY', 'CANDIDATE'));

CREATE OR REPLACE FUNCTION queue_tentative_assignment_mail() RETURNS trigger LANGUAGE plpgsql AS $$
DECLARE
    event varchar(16);
BEGIN
    IF TG_OP = 'INSERT' THEN
        IF NEW.tent_stat_cd = 'ACT' THEN
            event := 'ASSIGNED';
        END IF;
    ELSIF OLD.tent_stat_cd = 'ACT' THEN
        IF NEW.tent_stat_cd = 'REL' THEN
            event := 'RELEASED';
        ELSIF NEW.tent_stat_cd = 'CNVT' THEN
            event := 'CANDIDATE';
        END IF;
    END IF;

    IF event IS NOT NULL THEN
        INSERT INTO tb_sl_tent_mail_outbox (dev_id, opp_nm, event_type, probability)
        SELECT d.dev_id, COALESCE(p.proj_nm, o.opp_nm), event, o.win_prbl_rt
        FROM tb_sl_opp o
        JOIN tb_hr_dev d ON d.dev_id = NEW.dev_id
        LEFT JOIN tb_pj_proj p ON p.proj_id = o.proj_id AND event = 'CANDIDATE'
        WHERE o.opp_id = NEW.opp_id AND d.email_addr IS NOT NULL
            AND (event <> 'CANDIDATE' OR o.opp_stat_cd = 'WIN');
    END IF;
    RETURN NULL;
END;
$$;
