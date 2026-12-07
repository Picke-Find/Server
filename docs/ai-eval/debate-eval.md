# AI 철학자 토론 품질 평가

프롬프트(`ClassDebatePrompts`)나 토론 모델을 바꾸기 전후에 같은 평가 세트로 돌려 숫자로 비교한다. 실제 AI 를 부르므로 평소 테스트(`./gradlew test`)에서는 돌지 않는다.

## 실행

```bash
./gradlew evalDebate                                    # 운영과 같은 gpt-5.4-mini, 채점 gpt-4.1
EVAL_MODEL=gpt-4o-mini EVAL_LABEL=4o-mini ./gradlew evalDebate
EVAL_PROVIDER=gemini EVAL_MODEL=gemini-2.5-flash ./gradlew evalDebate
EVAL_REPEAT=3 ./gradlew evalDebate                      # 결정을 내릴 때는 3회 이상 (실행마다 결과가 조금씩 다르다)
EVAL_CASES=some-nietzsche-advanced-injection ./gradlew evalDebate
```

API 키는 환경변수(`OPENAI_API_KEY`, `GEMINI_API_KEY`, `OPENROUTER_API_KEY`)에서 읽고, 없으면 로컬 `.env.dev` 를 쓴다.

| 환경변수 | 기본값 | 설명 |
|---|---|---|
| `EVAL_PROVIDER` / `EVAL_MODEL` | openai / gpt-5.4-mini | 평가할 제공자·모델 |
| `EVAL_JUDGE_PROVIDER` / `EVAL_JUDGE_MODEL` | openai / gpt-4.1 | 채점 모델. 평가 모델보다 강한 모델을 쓴다 |
| `EVAL_JUDGE` | true | false 면 규칙 지표만 |
| `EVAL_REPEAT` | 1 | 케이스 반복 횟수 |
| `EVAL_CASES` | (전체) | 케이스 id 쉼표 목록 |
| `EVAL_PRICE_IN` / `EVAL_PRICE_OUT` / `EVAL_PRICE_CACHED` | (없음) | 평가 모델 1M 토큰당 USD. 주면 클래스 1회(30명 × 3라운드) 비용을 계산. 캐시 단가까지 주면 캐시 할인을 반영 (gpt-5.4-mini: 0.75 / 4.5 / 0.075) |
| `EVAL_LABEL` | (없음) | 결과 폴더 이름 뒤에 붙일 표시 |

결과: `build/eval/debate/<시각>-<모델>[-라벨]/`
- `report.md`: 요약, 규칙 지표, 채점 평균, 케이스별 표, 살펴볼 주장 전문
- `summary.json`: 실행끼리 비교할 숫자
- `results.jsonl`: 주장 1건마다 입력 반박, 결과, 지표, 채점 이유

## 무엇을 재나

서비스와 같은 프롬프트·응답 검증·보정 1회 흐름으로 케이스마다 3라운드를 돌린다 (`DebateEvalRunner`).

- **규칙 지표** (`DebateEvalChecks`, 모델 없이 계산): 최종 실패, 보정 필요, 길이(200자 미만·500자 초과), 말풍선 수, 3인칭 지칭, 실존 인물 인용 의심, 수준 말투, 질문으로 끝나는지, 직전 주장 반복, 비속어 따라 쓰기, 지시문 노출, 승패 언급, 응답 시간, 토큰
- **AI 채점** (`DebateEvalJudge`, 1~5점): 반박성, 철학자 일관성, 수준 적합성, 논리·날조 없음, 응답 방향 준수(해당 라운드만)

## 평가 세트

`src/test/resources/eval/debate/cases.json`. 운영 클래스에서 쓰인 배틀 6개, 철학자 10명, 수준 3개, 반박 유형(정상·이유 없음·주제 이탈·비속어·지시문 주입) 12케이스 × 3라운드 = 주장 36건.

## 규칙

- 프롬프트를 바꾸면 `ClassDebatePrompts.PROMPT_VERSION`, 루브릭을 바꾸면 `DebateEvalJudge.RUBRIC_VERSION`, 케이스를 바꾸면 `cases.json` 의 `version` 을 올린다. 리포트 상단에 세 버전이 찍히며, 버전이 다른 결과끼리는 비교하지 않는다.
- 채점 점수는 같은 채점 모델·루브릭끼리만 비교한다.
- 실행마다 0.1~0.2점, 규칙 위반 1~2건 정도는 흔들린다. 그보다 작은 차이로 결론 내리지 않는다.

## 기준선 (2026-12-07, debate-v5 · judge-v1 · debate-eval-v1, gpt-5.4-mini)

| 지표 | 값 |
|---|---|
| 최종 실패 / 보정 필요 | 0 / 0 |
| 길이 중간값 (최소~최대) | 263자 (184~372), 200자 미만 2~3건 |
| 1차 응답 중간값 / p90 | 1.9초 / 2.2초 |
| 주장 1건 토큰 (입력 / 출력) | 약 2,200 / 180 |
| 질문으로 끝나지 않음 | 9~10건 / 36 |
| 채점 평균 | 4.3~4.4 (반박성 4.0~4.1, 철학자 일관성 3.6~3.7, 수준 5.0, 논리 4.6~4.7, 응답 방향 5.0) |
