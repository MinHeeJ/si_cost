-- Existing application timestamps are Seoul wall times. Preserve their instants.

ALTER TABLE tb_bl_bill
    ALTER COLUMN cncl_dttm TYPE timestamptz USING cncl_dttm AT TIME ZONE 'Asia/Seoul',
    ALTER COLUMN reg_dttm TYPE timestamptz USING reg_dttm AT TIME ZONE 'Asia/Seoul',
    ALTER COLUMN mod_dttm TYPE timestamptz USING mod_dttm AT TIME ZONE 'Asia/Seoul';

ALTER TABLE tb_bl_dun_hist
    ALTER COLUMN reg_dttm TYPE timestamptz USING reg_dttm AT TIME ZONE 'Asia/Seoul';

ALTER TABLE tb_bl_rcpt
    ALTER COLUMN cncl_dttm TYPE timestamptz USING cncl_dttm AT TIME ZONE 'Asia/Seoul',
    ALTER COLUMN reg_dttm TYPE timestamptz USING reg_dttm AT TIME ZONE 'Asia/Seoul',
    ALTER COLUMN mod_dttm TYPE timestamptz USING mod_dttm AT TIME ZONE 'Asia/Seoul';

ALTER TABLE tb_bs_clnt
    ALTER COLUMN reg_dttm TYPE timestamptz USING reg_dttm AT TIME ZONE 'Asia/Seoul',
    ALTER COLUMN mod_dttm TYPE timestamptz USING mod_dttm AT TIME ZONE 'Asia/Seoul';

ALTER TABLE tb_bs_part
    ALTER COLUMN reg_dttm TYPE timestamptz USING reg_dttm AT TIME ZONE 'Asia/Seoul',
    ALTER COLUMN mod_dttm TYPE timestamptz USING mod_dttm AT TIME ZONE 'Asia/Seoul';

ALTER TABLE tb_bs_part_std
    ALTER COLUMN reg_dttm TYPE timestamptz USING reg_dttm AT TIME ZONE 'Asia/Seoul',
    ALTER COLUMN mod_dttm TYPE timestamptz USING mod_dttm AT TIME ZONE 'Asia/Seoul';

ALTER TABLE tb_cl_close
    ALTER COLUMN close_dttm TYPE timestamptz USING close_dttm AT TIME ZONE 'Asia/Seoul',
    ALTER COLUMN reg_dttm TYPE timestamptz USING reg_dttm AT TIME ZONE 'Asia/Seoul',
    ALTER COLUMN mod_dttm TYPE timestamptz USING mod_dttm AT TIME ZONE 'Asia/Seoul';

ALTER TABLE tb_cl_close_chk
    ALTER COLUMN chk_dttm TYPE timestamptz USING chk_dttm AT TIME ZONE 'Asia/Seoul',
    ALTER COLUMN reg_dttm TYPE timestamptz USING reg_dttm AT TIME ZONE 'Asia/Seoul',
    ALTER COLUMN mod_dttm TYPE timestamptz USING mod_dttm AT TIME ZONE 'Asia/Seoul';

ALTER TABLE tb_cl_close_hist
    ALTER COLUMN reg_dttm TYPE timestamptz USING reg_dttm AT TIME ZONE 'Asia/Seoul';

ALTER TABLE tb_co_mon_cost
    ALTER COLUMN reg_dttm TYPE timestamptz USING reg_dttm AT TIME ZONE 'Asia/Seoul',
    ALTER COLUMN mod_dttm TYPE timestamptz USING mod_dttm AT TIME ZONE 'Asia/Seoul';

ALTER TABLE tb_co_mon_pl
    ALTER COLUMN reg_dttm TYPE timestamptz USING reg_dttm AT TIME ZONE 'Asia/Seoul',
    ALTER COLUMN mod_dttm TYPE timestamptz USING mod_dttm AT TIME ZONE 'Asia/Seoul';

ALTER TABLE tb_co_part_setl
    ALTER COLUMN cnfm_dttm TYPE timestamptz USING cnfm_dttm AT TIME ZONE 'Asia/Seoul',
    ALTER COLUMN reg_dttm TYPE timestamptz USING reg_dttm AT TIME ZONE 'Asia/Seoul',
    ALTER COLUMN mod_dttm TYPE timestamptz USING mod_dttm AT TIME ZONE 'Asia/Seoul';

ALTER TABLE tb_co_part_setl_dtl
    ALTER COLUMN reg_dttm TYPE timestamptz USING reg_dttm AT TIME ZONE 'Asia/Seoul',
    ALTER COLUMN mod_dttm TYPE timestamptz USING mod_dttm AT TIME ZONE 'Asia/Seoul';

ALTER TABLE tb_co_prev_adj
    ALTER COLUMN reg_dttm TYPE timestamptz USING reg_dttm AT TIME ZONE 'Asia/Seoul',
    ALTER COLUMN mod_dttm TYPE timestamptz USING mod_dttm AT TIME ZONE 'Asia/Seoul';

ALTER TABLE tb_fi_biz_plan
    ALTER COLUMN reg_dttm TYPE timestamptz USING reg_dttm AT TIME ZONE 'Asia/Seoul',
    ALTER COLUMN mod_dttm TYPE timestamptz USING mod_dttm AT TIME ZONE 'Asia/Seoul';

ALTER TABLE tb_fi_card
    ALTER COLUMN reg_dttm TYPE timestamptz USING reg_dttm AT TIME ZONE 'Asia/Seoul',
    ALTER COLUMN mod_dttm TYPE timestamptz USING mod_dttm AT TIME ZONE 'Asia/Seoul';

ALTER TABLE tb_fi_card_mon
    ALTER COLUMN reg_dttm TYPE timestamptz USING reg_dttm AT TIME ZONE 'Asia/Seoul',
    ALTER COLUMN mod_dttm TYPE timestamptz USING mod_dttm AT TIME ZONE 'Asia/Seoul';

ALTER TABLE tb_fi_card_pay
    ALTER COLUMN reg_dttm TYPE timestamptz USING reg_dttm AT TIME ZONE 'Asia/Seoul',
    ALTER COLUMN mod_dttm TYPE timestamptz USING mod_dttm AT TIME ZONE 'Asia/Seoul';

ALTER TABLE tb_fi_corp_tax
    ALTER COLUMN reg_dttm TYPE timestamptz USING reg_dttm AT TIME ZONE 'Asia/Seoul',
    ALTER COLUMN mod_dttm TYPE timestamptz USING mod_dttm AT TIME ZONE 'Asia/Seoul';

ALTER TABLE tb_fi_item
    ALTER COLUMN reg_dttm TYPE timestamptz USING reg_dttm AT TIME ZONE 'Asia/Seoul',
    ALTER COLUMN mod_dttm TYPE timestamptz USING mod_dttm AT TIME ZONE 'Asia/Seoul';

ALTER TABLE tb_fi_loan
    ALTER COLUMN reg_dttm TYPE timestamptz USING reg_dttm AT TIME ZONE 'Asia/Seoul',
    ALTER COLUMN mod_dttm TYPE timestamptz USING mod_dttm AT TIME ZONE 'Asia/Seoul';

ALTER TABLE tb_fi_tax_pay
    ALTER COLUMN reg_dttm TYPE timestamptz USING reg_dttm AT TIME ZONE 'Asia/Seoul',
    ALTER COLUMN mod_dttm TYPE timestamptz USING mod_dttm AT TIME ZONE 'Asia/Seoul';

ALTER TABLE tb_fi_xfer
    ALTER COLUMN reg_dttm TYPE timestamptz USING reg_dttm AT TIME ZONE 'Asia/Seoul',
    ALTER COLUMN mod_dttm TYPE timestamptz USING mod_dttm AT TIME ZONE 'Asia/Seoul';

ALTER TABLE tb_hr_cand
    ALTER COLUMN reg_dttm TYPE timestamptz USING reg_dttm AT TIME ZONE 'Asia/Seoul',
    ALTER COLUMN mod_dttm TYPE timestamptz USING mod_dttm AT TIME ZONE 'Asia/Seoul';

ALTER TABLE tb_hr_cand_cntc
    ALTER COLUMN reg_dttm TYPE timestamptz USING reg_dttm AT TIME ZONE 'Asia/Seoul',
    ALTER COLUMN mod_dttm TYPE timestamptz USING mod_dttm AT TIME ZONE 'Asia/Seoul';

ALTER TABLE tb_hr_cand_skill
    ALTER COLUMN reg_dttm TYPE timestamptz USING reg_dttm AT TIME ZONE 'Asia/Seoul',
    ALTER COLUMN mod_dttm TYPE timestamptz USING mod_dttm AT TIME ZONE 'Asia/Seoul';

ALTER TABLE tb_hr_dev
    ALTER COLUMN reg_dttm TYPE timestamptz USING reg_dttm AT TIME ZONE 'Asia/Seoul',
    ALTER COLUMN mod_dttm TYPE timestamptz USING mod_dttm AT TIME ZONE 'Asia/Seoul';

ALTER TABLE tb_hr_dev_prc
    ALTER COLUMN reg_dttm TYPE timestamptz USING reg_dttm AT TIME ZONE 'Asia/Seoul',
    ALTER COLUMN mod_dttm TYPE timestamptz USING mod_dttm AT TIME ZONE 'Asia/Seoul';

ALTER TABLE tb_hr_dev_skill
    ALTER COLUMN reg_dttm TYPE timestamptz USING reg_dttm AT TIME ZONE 'Asia/Seoul',
    ALTER COLUMN mod_dttm TYPE timestamptz USING mod_dttm AT TIME ZONE 'Asia/Seoul';

ALTER TABLE tb_hr_dev_stat
    ALTER COLUMN reg_dttm TYPE timestamptz USING reg_dttm AT TIME ZONE 'Asia/Seoul',
    ALTER COLUMN mod_dttm TYPE timestamptz USING mod_dttm AT TIME ZONE 'Asia/Seoul';

ALTER TABLE tb_hr_mon_pay
    ALTER COLUMN reg_dttm TYPE timestamptz USING reg_dttm AT TIME ZONE 'Asia/Seoul',
    ALTER COLUMN mod_dttm TYPE timestamptz USING mod_dttm AT TIME ZONE 'Asia/Seoul';

ALTER TABLE tb_pj_asgn
    ALTER COLUMN reg_dttm TYPE timestamptz USING reg_dttm AT TIME ZONE 'Asia/Seoul',
    ALTER COLUMN mod_dttm TYPE timestamptz USING mod_dttm AT TIME ZONE 'Asia/Seoul';

ALTER TABLE tb_pj_asgn_hist
    ALTER COLUMN reg_dttm TYPE timestamptz USING reg_dttm AT TIME ZONE 'Asia/Seoul';

ALTER TABLE tb_pj_asgn_mon
    ALTER COLUMN reg_dttm TYPE timestamptz USING reg_dttm AT TIME ZONE 'Asia/Seoul',
    ALTER COLUMN mod_dttm TYPE timestamptz USING mod_dttm AT TIME ZONE 'Asia/Seoul';

ALTER TABLE tb_pj_drct_exps
    ALTER COLUMN reg_dttm TYPE timestamptz USING reg_dttm AT TIME ZONE 'Asia/Seoul',
    ALTER COLUMN mod_dttm TYPE timestamptz USING mod_dttm AT TIME ZONE 'Asia/Seoul';

ALTER TABLE tb_pj_issue
    ALTER COLUMN reg_dttm TYPE timestamptz USING reg_dttm AT TIME ZONE 'Asia/Seoul',
    ALTER COLUMN mod_dttm TYPE timestamptz USING mod_dttm AT TIME ZONE 'Asia/Seoul';

ALTER TABLE tb_pj_mnpw_plan
    ALTER COLUMN reg_dttm TYPE timestamptz USING reg_dttm AT TIME ZONE 'Asia/Seoul',
    ALTER COLUMN mod_dttm TYPE timestamptz USING mod_dttm AT TIME ZONE 'Asia/Seoul';

ALTER TABLE tb_pj_proj
    ALTER COLUMN reg_dttm TYPE timestamptz USING reg_dttm AT TIME ZONE 'Asia/Seoul',
    ALTER COLUMN mod_dttm TYPE timestamptz USING mod_dttm AT TIME ZONE 'Asia/Seoul';

ALTER TABLE tb_pj_proj_chg
    ALTER COLUMN reg_dttm TYPE timestamptz USING reg_dttm AT TIME ZONE 'Asia/Seoul',
    ALTER COLUMN mod_dttm TYPE timestamptz USING mod_dttm AT TIME ZONE 'Asia/Seoul';

ALTER TABLE tb_pj_proj_part
    ALTER COLUMN reg_dttm TYPE timestamptz USING reg_dttm AT TIME ZONE 'Asia/Seoul',
    ALTER COLUMN mod_dttm TYPE timestamptz USING mod_dttm AT TIME ZONE 'Asia/Seoul';

ALTER TABLE tb_pj_step
    ALTER COLUMN reg_dttm TYPE timestamptz USING reg_dttm AT TIME ZONE 'Asia/Seoul',
    ALTER COLUMN mod_dttm TYPE timestamptz USING mod_dttm AT TIME ZONE 'Asia/Seoul';

ALTER TABLE tb_pj_tk_dstrb
    ALTER COLUMN reg_dttm TYPE timestamptz USING reg_dttm AT TIME ZONE 'Asia/Seoul',
    ALTER COLUMN mod_dttm TYPE timestamptz USING mod_dttm AT TIME ZONE 'Asia/Seoul';

ALTER TABLE tb_pj_week_memo
    ALTER COLUMN reg_dttm TYPE timestamptz USING reg_dttm AT TIME ZONE 'Asia/Seoul',
    ALTER COLUMN mod_dttm TYPE timestamptz USING mod_dttm AT TIME ZONE 'Asia/Seoul';

ALTER TABLE tb_sl_aprv_hist
    ALTER COLUMN reg_dttm TYPE timestamptz USING reg_dttm AT TIME ZONE 'Asia/Seoul';

ALTER TABLE tb_sl_opp
    ALTER COLUMN reg_dttm TYPE timestamptz USING reg_dttm AT TIME ZONE 'Asia/Seoul',
    ALTER COLUMN mod_dttm TYPE timestamptz USING mod_dttm AT TIME ZONE 'Asia/Seoul';

ALTER TABLE tb_sl_opp_need
    ALTER COLUMN reg_dttm TYPE timestamptz USING reg_dttm AT TIME ZONE 'Asia/Seoul',
    ALTER COLUMN mod_dttm TYPE timestamptz USING mod_dttm AT TIME ZONE 'Asia/Seoul';

ALTER TABLE tb_sl_rcmd_log
    ALTER COLUMN act_dttm TYPE timestamptz USING act_dttm AT TIME ZONE 'Asia/Seoul',
    ALTER COLUMN reg_dttm TYPE timestamptz USING reg_dttm AT TIME ZONE 'Asia/Seoul';

ALTER TABLE tb_sl_tent_asgn
    ALTER COLUMN proc_dttm TYPE timestamptz USING proc_dttm AT TIME ZONE 'Asia/Seoul',
    ALTER COLUMN reg_dttm TYPE timestamptz USING reg_dttm AT TIME ZONE 'Asia/Seoul',
    ALTER COLUMN mod_dttm TYPE timestamptz USING mod_dttm AT TIME ZONE 'Asia/Seoul';

ALTER TABLE tb_sy_accs_log
    ALTER COLUMN act_dttm TYPE timestamptz USING act_dttm AT TIME ZONE 'Asia/Seoul',
    ALTER COLUMN reg_dttm TYPE timestamptz USING reg_dttm AT TIME ZONE 'Asia/Seoul';

ALTER TABLE tb_sy_adm_area
    ALTER COLUMN reg_dttm TYPE timestamptz USING reg_dttm AT TIME ZONE 'Asia/Seoul',
    ALTER COLUMN mod_dttm TYPE timestamptz USING mod_dttm AT TIME ZONE 'Asia/Seoul';

ALTER TABLE tb_sy_adm_hdong
    ALTER COLUMN reg_dttm TYPE timestamptz USING reg_dttm AT TIME ZONE 'Asia/Seoul',
    ALTER COLUMN mod_dttm TYPE timestamptz USING mod_dttm AT TIME ZONE 'Asia/Seoul';

ALTER TABLE tb_sy_ai_qna
    ALTER COLUMN qstn_dttm TYPE timestamptz USING qstn_dttm AT TIME ZONE 'Asia/Seoul',
    ALTER COLUMN reg_dttm TYPE timestamptz USING reg_dttm AT TIME ZONE 'Asia/Seoul',
    ALTER COLUMN mod_dttm TYPE timestamptz USING mod_dttm AT TIME ZONE 'Asia/Seoul';

ALTER TABLE tb_sy_automation_run
    ALTER COLUMN start_dttm TYPE timestamptz USING start_dttm AT TIME ZONE 'Asia/Seoul',
    ALTER COLUMN end_dttm TYPE timestamptz USING end_dttm AT TIME ZONE 'Asia/Seoul',
    ALTER COLUMN reg_dttm TYPE timestamptz USING reg_dttm AT TIME ZONE 'Asia/Seoul',
    ALTER COLUMN mod_dttm TYPE timestamptz USING mod_dttm AT TIME ZONE 'Asia/Seoul';

ALTER TABLE tb_sy_calc_rule
    ALTER COLUMN reg_dttm TYPE timestamptz USING reg_dttm AT TIME ZONE 'Asia/Seoul',
    ALTER COLUMN mod_dttm TYPE timestamptz USING mod_dttm AT TIME ZONE 'Asia/Seoul';

ALTER TABLE tb_sy_chg_hist
    ALTER COLUMN reg_dttm TYPE timestamptz USING reg_dttm AT TIME ZONE 'Asia/Seoul';

ALTER TABLE tb_sy_code
    ALTER COLUMN reg_dttm TYPE timestamptz USING reg_dttm AT TIME ZONE 'Asia/Seoul',
    ALTER COLUMN mod_dttm TYPE timestamptz USING mod_dttm AT TIME ZONE 'Asia/Seoul';

ALTER TABLE tb_sy_code_grp
    ALTER COLUMN reg_dttm TYPE timestamptz USING reg_dttm AT TIME ZONE 'Asia/Seoul',
    ALTER COLUMN mod_dttm TYPE timestamptz USING mod_dttm AT TIME ZONE 'Asia/Seoul';

ALTER TABLE tb_sy_code_map
    ALTER COLUMN reg_dttm TYPE timestamptz USING reg_dttm AT TIME ZONE 'Asia/Seoul',
    ALTER COLUMN mod_dttm TYPE timestamptz USING mod_dttm AT TIME ZONE 'Asia/Seoul';

ALTER TABLE tb_sy_delivery_task
    ALTER COLUMN sent_dttm TYPE timestamptz USING sent_dttm AT TIME ZONE 'Asia/Seoul',
    ALTER COLUMN reg_dttm TYPE timestamptz USING reg_dttm AT TIME ZONE 'Asia/Seoul',
    ALTER COLUMN mod_dttm TYPE timestamptz USING mod_dttm AT TIME ZONE 'Asia/Seoul';

ALTER TABLE tb_sy_menu
    ALTER COLUMN reg_dttm TYPE timestamptz USING reg_dttm AT TIME ZONE 'Asia/Seoul',
    ALTER COLUMN mod_dttm TYPE timestamptz USING mod_dttm AT TIME ZONE 'Asia/Seoul';

ALTER TABLE tb_sy_noti
    ALTER COLUMN read_dttm TYPE timestamptz USING read_dttm AT TIME ZONE 'Asia/Seoul',
    ALTER COLUMN noti_dttm TYPE timestamptz USING noti_dttm AT TIME ZONE 'Asia/Seoul',
    ALTER COLUMN reg_dttm TYPE timestamptz USING reg_dttm AT TIME ZONE 'Asia/Seoul',
    ALTER COLUMN mod_dttm TYPE timestamptz USING mod_dttm AT TIME ZONE 'Asia/Seoul';

ALTER TABLE tb_sy_oper_std
    ALTER COLUMN reg_dttm TYPE timestamptz USING reg_dttm AT TIME ZONE 'Asia/Seoul',
    ALTER COLUMN mod_dttm TYPE timestamptz USING mod_dttm AT TIME ZONE 'Asia/Seoul';

ALTER TABLE tb_sy_role
    ALTER COLUMN reg_dttm TYPE timestamptz USING reg_dttm AT TIME ZONE 'Asia/Seoul',
    ALTER COLUMN mod_dttm TYPE timestamptz USING mod_dttm AT TIME ZONE 'Asia/Seoul';

ALTER TABLE tb_sy_role_menu_auth
    ALTER COLUMN reg_dttm TYPE timestamptz USING reg_dttm AT TIME ZONE 'Asia/Seoul',
    ALTER COLUMN mod_dttm TYPE timestamptz USING mod_dttm AT TIME ZONE 'Asia/Seoul';

ALTER TABLE tb_sy_upld
    ALTER COLUMN aply_dttm TYPE timestamptz USING aply_dttm AT TIME ZONE 'Asia/Seoul',
    ALTER COLUMN reg_dttm TYPE timestamptz USING reg_dttm AT TIME ZONE 'Asia/Seoul',
    ALTER COLUMN mod_dttm TYPE timestamptz USING mod_dttm AT TIME ZONE 'Asia/Seoul';

ALTER TABLE tb_sy_upld_err
    ALTER COLUMN reg_dttm TYPE timestamptz USING reg_dttm AT TIME ZONE 'Asia/Seoul',
    ALTER COLUMN mod_dttm TYPE timestamptz USING mod_dttm AT TIME ZONE 'Asia/Seoul';

ALTER TABLE tb_sy_user
    ALTER COLUMN pwd_chg_dttm TYPE timestamptz USING pwd_chg_dttm AT TIME ZONE 'Asia/Seoul',
    ALTER COLUMN last_login_dttm TYPE timestamptz USING last_login_dttm AT TIME ZONE 'Asia/Seoul',
    ALTER COLUMN mfa_expr_dttm TYPE timestamptz USING mfa_expr_dttm AT TIME ZONE 'Asia/Seoul',
    ALTER COLUMN reg_dttm TYPE timestamptz USING reg_dttm AT TIME ZONE 'Asia/Seoul',
    ALTER COLUMN mod_dttm TYPE timestamptz USING mod_dttm AT TIME ZONE 'Asia/Seoul';

ALTER TABLE tb_sy_user_pref
    ALTER COLUMN reg_dttm TYPE timestamptz USING reg_dttm AT TIME ZONE 'Asia/Seoul',
    ALTER COLUMN mod_dttm TYPE timestamptz USING mod_dttm AT TIME ZONE 'Asia/Seoul';

ALTER TABLE tb_sy_user_role
    ALTER COLUMN reg_dttm TYPE timestamptz USING reg_dttm AT TIME ZONE 'Asia/Seoul',
    ALTER COLUMN mod_dttm TYPE timestamptz USING mod_dttm AT TIME ZONE 'Asia/Seoul';

ALTER TABLE tb_sy_user_scope
    ALTER COLUMN reg_dttm TYPE timestamptz USING reg_dttm AT TIME ZONE 'Asia/Seoul',
    ALTER COLUMN mod_dttm TYPE timestamptz USING mod_dttm AT TIME ZONE 'Asia/Seoul';
