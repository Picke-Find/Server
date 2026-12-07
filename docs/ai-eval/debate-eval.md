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

## 기록

채점 루브릭이 바뀌면 점수가 달라지므로 같은 judge 버전끼리만 비교한다.

| 날짜 | 프롬프트 | 채점 | 반복 | 철학자 일관성 | 반박성 | 질문으로 안 끝남 | 말투 위반 | 200자 미만 | 1차 응답 | 입력 토큰 | 채점 평균 |
|---|---|---|---|---|---|---|---|---|---|---|---|
| 2026-12-07 | debate-v5 | judge-v1 | 1회 (36건) | 3.6~3.7 | 4.0~4.1 | 9~10 | 0~2 | 2~3 | 1.9초 | 2,225 | 4.3~4.4 |
| 2026-12-07 | debate-v5 | judge-v3 | 3회 (108건) | 3.5 | 4.0 | 22 | 2 | 5 | 1.8초 | 2,224 | 4.4 |
| 2026-12-07 | **debate-v6** (#785 철학자 카드·질문 마무리) | judge-v3 | 3회 (108건) | **3.9** | 4.1 | **3** | 1 | 3 | 1.9초 | 2,709 | 4.5 |

- judge-v1: 기준 설명만 있는 1~5점
- judge-v2: 철학자 일관성을 프롬프트와 상관없이 같은 철학자 카드로 채점 (카드를 넣은 프롬프트가 채점에서 유리해지지 않게)
- judge-v3: 철학자다운 문장을 근거로 먼저 뽑고, 점수 구간별 기준을 명시. v2 는 개념 이름을 직접 쓰지 않으면 내용으로 논증했어도 감점해 프롬프트 규칙("개념 이름만 꺼내지 않는다")과 어긋났다
