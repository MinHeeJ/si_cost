-- 청구·입금 재무 알림 2종 (2026-11-27 회의 수정 2번)
-- INVC_MISS: 청구일이 지났는데 세금계산서 번호가 없으면 청구일 다음 날 09시에 재무(FIN)에게 1회 시스템 알림
-- RCPT_MISS: 입금 예정일이 지났는데 미수가 남아 있으면(세금계산서 번호가 있는 청구만) 예정일 다음 날 09시에 재무(FIN)에게 1회 시스템 알림
-- 적용일: 이 코드 행의 등록일(REG_DTTM). 청구일·입금 예정일이 적용일 이전인 청구는 알림 대상이 아니다.
INSERT INTO TB_SY_CODE (CODE_GRP_ID, CODE, CODE_NM, SORT_ORD, USE_YN, DEL_YN, CODE_VAL, UNIT_NM, ADD_VAL1, ADD_VAL2, REG_USER_ID) VALUES
('NOTI_TYPE', 'INVC_MISS', '세금계산서 미발행', 7, 'Y', 'N', NULL, NULL, NULL, NULL, 'SYSTEM'),
('NOTI_TYPE', 'RCPT_MISS', '입금 미확인', 8, 'Y', 'N', NULL, NULL, NULL, NULL, 'SYSTEM');

ALTER TABLE TB_SY_DELIVERY_TASK DROP CONSTRAINT CK_TB_SY_DELIVERY_TASK_03;
ALTER TABLE TB_SY_DELIVERY_TASK ADD CONSTRAINT CK_TB_SY_DELIVERY_TASK_03
    CHECK (NOTI_TYPE_CD IN ('DUN', 'WTHDR', 'CASH_SHORT', 'UPLD_DONE', 'AI_DONE', 'QUOTE_REJ', 'INVC_MISS', 'RCPT_MISS'));

COMMENT ON COLUMN TB_SY_NOTI.NOTI_TYPE_CD IS '알림유형코드: DUN 미수 / WTHDR / CASH_SHORT / UPLD_DONE / AI_DONE / QUOTE_REJ / INVC_MISS 세금계산서 미발행 / RCPT_MISS 입금 미확인 (8종, Q-공통-7, 2026-11-27 회의)';
