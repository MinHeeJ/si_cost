UPDATE tb_sy_menu
SET use_yn = 'N',
    mod_user_id = 'SYSTEM',
    mod_dttm = CURRENT_TIMESTAMP
WHERE scrn_id = 'UI-26'
  AND use_yn = 'Y';
