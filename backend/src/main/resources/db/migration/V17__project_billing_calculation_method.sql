ALTER TABLE tb_pj_proj
    ADD COLUMN bill_calc_cd VARCHAR(3) NOT NULL DEFAULT 'MM',
    ADD CONSTRAINT ck_tb_pj_proj_bill_calc
        CHECK (bill_calc_cd = 'MM' OR (bill_calc_cd = 'DAY' AND ctrt_type_cd IN ('MO', 'DP')));

ALTER TABLE tb_pj_asgn_mon
    ADD COLUMN bill_calc_cd VARCHAR(3) NOT NULL DEFAULT 'MM',
    ADD COLUMN bill_basis_day_cnt NUMERIC(2,0),
    ADD CONSTRAINT ck_tb_pj_asgn_mon_bill_calc
        CHECK (bill_calc_cd IN ('MM', 'DAY')
            AND (bill_calc_cd = 'MM' OR bill_basis_day_cnt IS NOT NULL)
            AND (bill_basis_day_cnt IS NULL OR bill_basis_day_cnt BETWEEN input_day_cnt AND 31));

INSERT INTO tb_sy_code_grp(code_grp_id, code_grp_nm, sys_code_yn, val_code_yn, sort_ord, use_yn, reg_user_id)
VALUES ('BILL_HOL', '청구 공휴일 (YYYYMMDD)', 'N', 'N',
        (SELECT COALESCE(MAX(sort_ord), 0) + 1 FROM tb_sy_code_grp), 'Y', 'SYSTEM');

COMMENT ON COLUMN tb_pj_proj.bill_calc_cd IS '청구 계산 방식: MM 달력일, DAY 근무일';
COMMENT ON COLUMN tb_pj_asgn_mon.bill_calc_cd IS '해당 배정월에 적용한 청구 계산 방식';
COMMENT ON COLUMN tb_pj_asgn_mon.input_day_cnt IS '해당 배정월 투입일수: 적용 방식에 따른 달력일 또는 근무일';
COMMENT ON COLUMN tb_pj_asgn_mon.bill_basis_day_cnt IS '해당 배정월 전체 기준 일수. 이전 MM 자료는 해당 월의 달력일수 사용';
