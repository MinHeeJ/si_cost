-- 법인카드 대금 확장 (2026-11-27 회의 6-1·6-2 / 수정 8·9번)
-- 1) 카드 관리자(소지자) 이름을 카드에 둔다. 직접 입력, 비워 둘 수 있다.
-- 2) 카드별·월별 기준액과 추가금액을 둔다.
--    기준액은 바꾼 달에만 저장하고, 그 달 기준액 = 그 달 또는 그 이전 달 중 가장 최근에 저장한 값(없으면 0).
--    이월금액(지난달 잔액, 1월은 0, 마이너스도 이월)과 잔액(기준액 + 이월금액 + 추가금액 - 결제금액)은 저장하지 않고 계산한다.
-- 3) 법인카드 대금 엑셀 일괄 업로드(B13, UI-10) 양식코드.
ALTER TABLE TB_FI_CARD ADD COLUMN IF NOT EXISTS CARD_MGR_NM VARCHAR(50);
ALTER TABLE TB_FI_CARD_PAY ADD COLUMN IF NOT EXISTS BASE_AMT NUMERIC(15);
ALTER TABLE TB_FI_CARD_PAY ADD COLUMN IF NOT EXISTS ADD_AMT NUMERIC(15);

COMMENT ON COLUMN TB_FI_CARD.CARD_MGR_NM IS '카드관리자명: 카드를 들고 있는 사람 이름(직접 입력, 비워 둘 수 있음)';
COMMENT ON COLUMN TB_FI_CARD_PAY.BASE_AMT IS '기준액: 이 달부터 쓰는 카드별 월 기준액(수기). 바꾼 달에만 저장하고 비면 이전 달 값을 이어받음';
COMMENT ON COLUMN TB_FI_CARD_PAY.ADD_AMT IS '추가금액: 그 달에만 기준액 외에 더 준 금액(수기). 비면 0';

INSERT INTO TB_SY_CODE (CODE_GRP_ID, CODE, CODE_NM, SORT_ORD, USE_YN, DEL_YN, CODE_VAL, UNIT_NM, ADD_VAL1, ADD_VAL2, REG_USER_ID) VALUES
('FORM_TYPE', 'B13', '법인카드 대금', 11, 'Y', 'N', NULL, NULL, NULL, NULL, 'SYSTEM');
COMMENT ON COLUMN TB_SY_UPLD.FORM_TYPE_CD IS '양식유형코드: B1 급여 / B2 재무항목 / B5 투입목록 / B6 턴키배분표 / B7 거래처 / B8 개발자 / B9 프로젝트 / B10 사업계획 / B11 전년손익 / B12 청구·입금 / B13 법인카드 대금';
