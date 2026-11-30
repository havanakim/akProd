# TB_PC_CONDITION · CP 수치 통합 테이블

CP_mono(CP14, 모노)와 CP_Colored(CP3, 컬러)를 `[dbo].[TB_PC_CONDITION]` 하나로 합쳤다.
DB에는 [scripts/pc-condition-schema.sql](scripts/pc-condition-schema.sql)을 1회 적용한다.
이 스크립트는 기존 두 테이블의 자료를 옮긴 뒤 같은 트랜잭션에서 CP_mono와 CP_Colored를 삭제한다.
그래서 적용 후에는 이 테이블을 쓰는 앱 버전만 동작한다.

| 컬럼 | 내용 |
|---|---|
| REQUEST_ID | bigint, 시퀀스 `dbo.SEQ_PC_CONDITION`에서 발급. 기존 UUID는 옮기지 않음 |
| DEVICE_CODE | 사출기 호기: CP C01~C16, PB P01~P16 (기존 MACHINE_CODE) |
| ROUND_NO | 차수 1, 2, 3… (호기와 함께 선택, 옮긴 기존 자료는 NULL) |
| USER_ID | 작업자 |
| CAPTURED_AT | 현지 촬영/불러오기 시각 |
| INSERT_AT | 서버 등록 시각 (기존 REGISTERED_AT) |
| REG_DT | 등록일 `YYYYMMDD` (char(8)). INSERT 때 DB가 현재일로 자동 입력, UPDATE 때는 그대로 둠 ([scripts/pc-condition-reg-dt.sql](scripts/pc-condition-reg-dt.sql), AKEP 적용 완료) |
| JSON1 | CP 사출/보압(mono)(CP_mono 메뉴의 모든 화면), 사출/보압(color), PB 사출/보압 메뉴의 입력값 JSON |
| JSON2 | CP 계량/배압(m)(S5~S1·MIRACON-I), 계량/흘림방지(c), PB 계량/배압 메뉴의 입력값 JSON |
| JSON3 | 추가 JSON 값용 예비 컬럼 |
| PHOTO_COUNT | 사진 수 (현재는 항상 0) |

## 저장 규칙

- 한 행 = 하루 · 호기(DEVICE_CODE) · 차수(ROUND_NO). 저장할 때 메뉴와 관계없이 같은 날(CAPTURED_AT 날짜),
  같은 호기, 같은 차수의 행이 있는지 확인한다. 없을 때만 INSERT하고, 있으면 그 행의 메뉴 컬럼(JSON1 또는 JSON2)만
  UPDATE한다. 작업자·촬영시각·등록시각은 바꾸지 않는다. 컬럼은 화면이 아니라 메뉴로 정한다.
- 같은 날·호기·차수 행 찾기는 호기 기준이다(한 호기는 모노 또는 컬러 화면 중 하나). JSON에는 `"SCREEN"`을 넣지 않는다.
- 저장자료 조회는 JSON의 `"HMI"`로 모노(`"M"`)와 컬러(`"C"`) 메뉴를 나눈다. `"HMI"`가 없는 예전 JSON은 양쪽 조회에 모두 나온다.
- 모든 메뉴에서 `"NOT_DISPLAYED"`를 넣지 않는다. 표시 없음 항목은 FIELDS에 null로만 남는다.
- 컬러 메뉴의 FIELDS에서 사출 1~5단과 계량 1~5단 항목은 짧은 이름으로 저장한다.
  사출: `INJECT_n_PRESSURE`→`IPn`, `_SPEED`→`IVn`, `_TIME`→`ITn`, `_POSITION`→`IFn` (예: `IP5`).
  계량: `METER_n_PRESSURE`→`RPn`, `_SPEED`→`RVn`, `_POSITION`→`Sn`, `_BACK_PRESSURE`→`BPn` (예: `RP1`).
  보압(`HOLD_…`)과 흘림방지(`SUCKBACK_…`) 항목은 그대로이고,
  이전에 저장된 `INJECT_…`·`METER_…` 이름도 조회 화면에서 그대로 읽는다. 컬러 조회 화면의 사출·계량 칸에는
  저장 이름을 값 위에 함께 표시한다 (예: `IP5` / `78`).
  이미 저장된 자료의 이름은 [scripts/pc-condition-rename-fields.sql](scripts/pc-condition-rename-fields.sql)로
  바꿨다 (AKEP 적용 완료, 2026-11-24: REQUEST_ID 22·23). 다시 실행해도 안전하다.
- JSON 맨 앞에 `"HMI"`(컬러 메뉴 `"C"`, 모노 메뉴 `"M"`)를 넣고, 이어서 `"MACHINE"`(호기), `"ROUND"`(차수),
  `"SCREEN_TYPE"`을 저장한다. SCREEN_TYPE은
  사출/보압 `INJECTION_HOLDING`, 계량 `METERING_BACK_PRESSURE`, MIRACON-I `METERING_MIRACON`이다.
- 한 메뉴 안의 여러 화면(CP_mono의 사출/보압·계량 S5~S1, 계량/배압(m)의 S5~S1·MIRACON-I)은 같은 컬럼이므로,
  같은 날·호기·차수에서는 나중에 저장한 화면이 앞의 값을 덮어쓴다.
- 차수가 없는 예전 임시저장 건은 비교할 수 없으므로 항상 새 행으로 들어간다.
- 저장자료 조회의 삭제는 그 메뉴의 JSON만 지운다. 같은 행에 다른 컬럼 값이 남아 있으면 행은 남고,
  없으면 행을 삭제한다.
- PAYLOAD_SHA256과 요청 단위 중복 확인은 없다.
- [scripts/pc-condition-color-merge.sql](scripts/pc-condition-color-merge.sql)(AKEP에 적용 완료)은
  CK_TB_PC_CONDITION_KIND를 "JSON1 또는 JSON2 중 하나 이상"으로 바꾸고,
  같은 날·호기·차수를 찾는 인덱스를 추가한다.

```sql
SELECT REQUEST_ID, DEVICE_CODE, ROUND_NO, USER_ID, CAPTURED_AT,
       JSON_VALUE(JSON1,'$.FIELDS.IP5') AS IP5,      -- 사출/보압
       JSON_VALUE(JSON2,'$.FIELDS.S5') AS S5         -- 계량
FROM [dbo].[TB_PC_CONDITION]
WHERE DEVICE_CODE = 'C05' AND CAPTURED_AT >= '2026-11-23' AND CAPTURED_AT < '2026-11-24'
ORDER BY ROUND_NO;
```

## PB 메뉴 (2026-11-27)

- 메인 화면 등록·조회에 `PB 사출/보합`, `PB 계량/배압`을 추가했다. 기존 모노 메뉴는 `CP 사출/보합(mono)`, `CP 계량/배압(m)`로 이름을 바꿨다.
- 호기는 P01~P16, JSON `"HMI":"P"`. PB 조회는 `"HMI":"P"`인 자료만 보여 주고(HMI 없는 예전 자료는 CP로 본다), CP 조회에는 PB 자료가 나오지 않는다.
- SCREEN_TYPE: PB 사출/보압 `PB_INJECTION_HOLDING`(JSON1), PB 계량/배압 `PB_METERING_BACK_PRESSURE`(JSON2).
- PB 사출/보압: 사진 OCR 항목 IF5~IF1·IF0, IP5~IP1, IV5~IV1, HP1, HT1 + 공정관리일지의 직접 입력 항목
  (MOLD_NO, ITEM_NAME, SPEC, CAVITY, CT_INJECT, CT_COOL, CYCLE_TIME, NH, H4~H1, HOLD_GAUGE, SCREW_RPM, WATER_TEMP,
  METER_TIME, HOPPER_DRYER, SHOT_WEIGHT, PRODUCT_WEIGHT, ROBOT_DWELL, OIL_TEMP, MATERIAL, REMAIN_DIST, HUMIDITY,
  ROOM_TEMP, NOTE). MOLD_NO·ITEM_NAME·SPEC·MATERIAL·NOTE는 문자, 나머지는 숫자. 모두 FIELDS에 저장한다.
- PB 계량/배압: S5~S1, RV5~RV1, BP5~BP1 (CP 계량 화면과 같은 키).
- PB 계량/배압은 HYUNDAI MIRACON-I 화면(PB 6호기)을 기본으로 하고, S5~S1 화면도 선택할 수 있다(SCREEN_TYPE `METERING_MIRACON` / `PB_METERING_BACK_PRESSURE`).
- MIRACON-I 글꼴의 빗금 0은 8로 잘못 읽히므로 8이 든 값은 자동 입력하지 않았다. 이제 `MiraconEightGlyph`가 글자 모양
  (가운데 가로획 + 위아래 구멍 = 진짜 8, 왼쪽 아래→오른쪽 위 빗금 = 0)을 같은 칸의 0과 비교해 확인하고, 두 번 이상 확인된 8만 채운다.
  PB 6호기 사진 5장: 빈칸 26→6, 오입력 0. CP MIRACON 사진의 0→8 오인식(68, 83, 30.8, 40.8 …)은 모두 계속 거부된다.
- PB 사출/보합은 HYUNDAI MIRACON-I 사출 및 보압 화면(PB 6호기)을 기본으로 하고, 일지 양식(IF5~IF0) 화면도 선택할 수 있다.
  SCREEN_TYPE `INJECTION_MIRACON`(JSON1). 같은 뜻의 사출/보압 키로 저장한다: IP4~IP1, IV4~IV1, 사출 위치 S4~S1 → `IF4`~`IF1`,
  `S0`, HP3~HP1, 보압 시간 IHT(HP3 열) → `HT3`, HT2, HT1. 입력·조회 화면에는 화면에 찍힌 이름(S4, IHT)으로 보인다.
  공정관리일지 직접 입력 항목은 두 사출 화면 모두에 있다. 이 화면도 MIRACON 글꼴이라 진짜 8 확인을 거친다.
- PB 조회 화면(목록·상세)은 위/아래 여백을 줄였다(CP 조회 화면은 그대로).
- 커서 칸(HMI 커서가 놓인 값: 노란 박스 안의 어두운 숫자, 예: PB 6호기 IHT 030.0, CP IV1 02.7)은 `CursorCell`이 박스를 찾아
  잘라 반전한 뒤 따로 읽는다. 박스는 가로:세로 1.4~3.6, 안쪽 55~92%가 밝은 영역만 인정한다(구분선·반사광 제외).
  커서 칸 읽기 값은 화면 표시 형식(예: IV 00.0, HT 000.0)과 맞을 때만 후보가 된다(가려진 끝자리 때문에 02.7→02 방지).
  읽은 값이 없으면 이전 후보를 되살리고 일반 경로로 읽는다. MIRACON 화면에서는 한 번만 읽힌 값도 다시 읽는다.
  결과(오입력 0): PB 6호기 사출 4장 빈칸 24→17(IHT 0→2장), CP 사출 6장 빈칸 8→7, CP MIRACON 계량 빈칸 24→21.
- MIRACON 화면의 HP 000: 원본 픽셀에서 세 글자가 모두 0으로 확인된 값("원본 0 글자 검증")은 축소 사진에도 두 번 읽기 규칙 없이 채운다
  (HP 칸만, 세 자리 고정). PB 6호기 사진에서 HP2/HP1 000은 8칸 중 7칸 확인, HP3 043은 한 번도 000으로 확인되지 않았다.
  결과(오입력 0): PB 6호기 사출 4장 빈칸 17→12. 7번 사진은 HP 줄 머리글을 찾지 못해 HP3~HP1이 비어 있다.
- 보압 HP 머리글: HT 줄과 같은 높이이거나 그 아래에서 찾은 HP3~HP1은 MIRACON-I 그래프 설명("<— HP3 <— HP2 <— HP1")이므로 버리고,
  HT 머리글에서 IP→IV 한 줄 간격만큼 위에 둔다. HP 값이 아직 하나도 없으면 HP 줄과 HT 줄 사이를 한 번 확대해 읽고,
  값(OCR 단어, 안 되면 밝은 글자 덩어리)이 HP 머리글 수와 같을 때만 머리글을 각 값 위로 옮긴다(MIRACON-I는 HP 열이 HT 열보다 왼쪽).
  결과(오입력 0): PB 6호기 사출 4장 빈칸 12→9(7번 사진 HP3=43, HP2/HP1=0), CP 사출·MIRACON 계량 변화 없음.
- 커서 칸 끝자리: 커서 박스가 마지막 숫자를 가려 OCR이 "030."처럼 읽으면, `CursorCell.complete`가 같은 칸의 글자들과 비교해 보완한다.
  6/8/9로 읽힌 글자가 칸의 0과 뚜렷하게 같으면 0으로 바꾸고("930."→"030."), 같은 숫자로 읽힌 글자끼리는 닮고 다른 숫자끼리는 달라야 하며
  ("330."·"000." 거부), 가려진 끝자리가 칸의 0과 닮았을 때만 ".0"을 붙인다(잘린 3은 거부). 커서 칸에서 값을 읽으면 이전 후보 중 같은 값은 표를 더한다.
  결과(오입력 0): PB 6호기 사출 4장 빈칸 9→7(IHT 4장 모두 채움), CP 사출·MIRACON 계량 변화 없음.
- MIRACON-I 사출 S0: S0 머리글을 못 찾으면 IF1(S1)에서 열 간격만큼 오른쪽에 둔다(사진이 기울어 간격이 넓어지면 마지막 간격의 증가분까지 반영).
  위치 줄의 마지막 칸은 값(152.0)이 머리글보다 오른쪽으로 길어 읽기 영역을 한 칸 간격 가까이 넓힌다.
  소수점 뒤 0을 글자(E·C·G)로 읽은 경우("152. E")는 8로 바꿔 원본 픽셀 0 확인을 거치고, 그 자리만 0으로 바뀔 때만 인정한다(MIRACON-I 사출 화면만).
  결과(오입력 0): PB 6호기 사출 4장 빈칸 7→4(9·10번 S0, 9번 IF1), CP 사출·MIRACON 계량 변화 없음.
- 같은 줄 0 비교: 반사광 때문에 원본 0 확인이 안 되는 HP 칸(예: 000이 800으로 판독)은, 같은 줄에서 000으로 확인된 HP 칸과 글자별로 비교한다
  (`ZeroPeer`). 두 칸 모두 자기 머리글을 중심으로 같은 폭으로 잘라 단위(Kg/cm²)는 넣지 않으며, 세 글자 모두 확인된 0과 닮았을 때만 000으로 채운다.
  PB 6호기 사진 4장: HP2 000은 0.80~0.96, HP3 043의 4·3은 0.48~0.67로 한 번도 통과하지 않았다.
  결과(오입력 0): PB 6호기 사출 4장 빈칸 4→3(8번 HP2), CP 사출·MIRACON 계량 변화 없음.
- 빗금 0 정리(MIRACON 화면): 8 형태 확인에서 8이 뚜렷한 빗금 0(대각선 0.50 이상)으로 두 번 이상 측정되고 진짜 8로 확인된 적이 없는 값은,
  그 8을 0으로 바꾼 값이 후보에 있으면 그 값에 양보한다(예: 40.8 → 40).
  결과(오입력 0): PB 6호기 사출 4장 빈칸 3→2(7번 IV2), CP MIRACON 계량 27→26(MRS 40), CP 사출 변화 없음.
- 메인 화면: 등록·조회 모두 CP 메뉴와 PB 메뉴 사이에 구분선을 넣고, CP 메뉴도 PB처럼 한 줄에 한 HMI(왼쪽 사출, 오른쪽 계량)로 배치했다
  (1줄 color: 사출/보합(c)·계량/흘림방지(c), 2줄 mono: 사출/보합(m)·계량/배압(m)).
- 빗금 0 → 0 (MIRACON 화면): 8이 뚜렷한 빗금 0으로 두 번 이상 측정되고 진짜 8로 확인된 적 없는 값은 그 8을 0으로 바꾼 값으로 합친다
  (예: 08.0 → 00.0, 같은 칸 0과 대각선 0.52 vs 0.54·0.55). 8이 한 번이라도 뚜렷한 빗금 0으로 측정되고 진짜 8이 아닌 값(28.0)은 경쟁 후보에서 뺀다.
  결과(오입력 0): PB 6호기 사출 4장 빈칸 2→1(9번 HT1), MIRACON 계량(CP·PB) 빈칸 26→21, CP 사출 변화 없음.
  9번 IP4(038)는 8의 빗금 수치가 0.39로 진짜 8(0.34 이하)과 빗금 0(0.55 이상) 사이라 채우지 않는다.
- PB 사출/보합 화면 종류: MIRACON-I 사출 및 보압(PB 6호기)과 HYUNDAI 5단 사출 및 보압(PBI-IMM-02, CP_mono와 같은 배치:
  IF5~IF1·S0, IP5~IP1, IV5~IV1, HP5~HP1, HT5~HT1, SCREEN_TYPE `INJECTION_HOLDING`, JSON1, "HMI":"P"). 공정관리일지 직접 입력 항목은 두 화면 모두.
  처음에 일지 양식으로 만든 PB_INJECTION 화면(IF0·HP1·HT1)은 메뉴에서 뺐고, 이미 저장된 자료는 조회에서 그대로 보인다.
- PB 사출 화면 자동 인식: MIRACON-I 사출 화면에서 5단 머리글(IP5·IV5·HP5·HT5·IF5)이 2개 이상 보이면 5단 화면으로, 5단 화면에서 S4~S1
  머리글이 보이면 MIRACON-I로 바꿔 다시 읽는다(첫 사진). PBI-IMM-02 사진과 PB 6호기 사진 4장 모두 양방향 확인.
- 글자 일관성(`GlyphConsistency`, 모든 화면): 2·3·6으로 읽힌 글자가 같은 칸의 0과 닮고(0.80 이상, 다른 숫자보다 0.15 이상 높음)
  빗금 0의 대각선(0.45 이상)을 보이면 0으로 바꾼다(PBI-IMM-02 HT2 200.0 → 000.0). 진짜 8은 격자로는 0과 닮지만 대각선이 낮아 그대로 둔다.
- 커서 칸 찾기: 넓은 칸 안의 작은 커서 박스(HP1 040)도 찾도록 가장 밝은 행 묶음으로 박스를 잡고, 위아래 가장자리 흐린 행은 잘라내며,
  벽에서 벽까지 밝은 행이 2줄 이상 있어야 박스로 본다(IP1 ▓040 같은 굵은 숫자는 제외).
  커서 칸 값은 화면과 관계없이 확인되지 않은 8/9가 있으면 채우지 않는다(HP1 040이 840·848로 읽힘).
  결과(오입력 0): PBI-IMM-02 26칸 중 24칸(HP1·HT1 빈칸), PB 6호기 사출·CP 사출·MIRACON 계량 변화 없음.
- 글자 일관성 8 → 0: 8로 읽힌 글자도 같은 칸 0과 격자로 닮고, 빗금·가운데 가로획 수치가 그 0과 0.10 이내로 같으면 0으로 바꾼다
  (PBI-IMM-02 HT1 820.0 → 020.0: 8 0.32/0.17, 0 0.35/0.14~0.16). 진짜 8은 옆 0보다 가로획이 뚜렷해 그대로 둔다(PB 6호기 08·080.0·038).
  OCR 단어 상자가 첫 글자를 자르는 경우가 있어 이 검사의 잘라내기 여백을 숫자 높이의 절반으로 넓혔다.
  결과(오입력 0): PBI-IMM-02 26칸 중 25칸(HT1 해결), MIRACON 계량 빈칸 21→20(CP MR3), PB 6호기 사출·CP 사출 변화 없음.
  PBI HP1(커서 칸 040)은 반전된 글자가 같은 줄의 확인된 0과도 비교가 안 되어(0.43~0.58) 빈칸으로 둔다.
- 진짜 8 확인 보강(MIRACON): 칸의 0이 빗금이 흐려도, 8의 가운데 가로획이 그 0보다 0.25 이상 뚜렷하고 빗금이 0.40 이하면 진짜 8로 본다
  (PB 6호기 9번 IP4 038: 8 0.39/0.41, 0 0.31/0.08). 지금까지 측정한 빗금 0(대각선 0.55 이상)은 이 조건을 통과할 수 없다.
- IP 칸도 HP처럼 세 자리 고정으로 원본 0 확인을 한다(038의 일부만 보고 0으로 판정하던 문제 해결).
  결과(오입력 0): PB 6호기 사출 4장 모든 칸 정답(빈칸 1→0), CP 사출·MIRACON 계량·PBI-IMM-02 변화 없음.
