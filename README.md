# MasakGramPrompt

**BITP 3123 — Distributed Application Development | Sem 2 2025/2026 | Group 3**

Nutritional Analytics from Code-switched Gastronomy Influencer Reels Using Prompt Engineering and Large Language Models.

MasakGramPrompt extracts structured nutritional information (recipe name, ingredients, quantities, and nutrition values) from Malaysian Instagram cooking reel transcripts using local LLMs, across a controlled batch of 800 experiments (40 transcripts × 5 models × 4 prompt techniques), and evaluates the results against manually annotated ground truth data with automated hallucination detection.

## Group Members

| Matric No | Name |
|---|---|
| B032410881 | Saillesh A/L Gopal Krishnan |
| B032410882 | Jaykesav Menon |
| B032410879 | Thines Kumaar A/L Siva Subramaniam |
| B032310880 | Preevitha A/L Nithiyananthan |

## Tech Stack

- **Backend:** Java 17, Spring Boot 3.2.5, Spring JDBC (`JdbcTemplate`, no JPA/Hibernate)
- **LLM integration:** LangChain4j 1.11.0 + Ollama (local inference)
- **Database:** MariaDB (via XAMPP)
- **Transcription pipeline:** Faster-Whisper + yt-dlp
- **Models evaluated:** Llama 3.2 3B Instruct, Phi-4-mini 3.8B Instruct, Qwen 2.5 3B Instruct, Gemma-SEA-LION v4 4B, MedGemma 4B
- **Prompt techniques:** zero-shot, few-shot, chain-of-thought, structured-output

## Project Structure

```
project/
├── src/main/java/edu/utem/ftmk/masakgramprompt/
│   ├── controller/      # REST endpoints (experiments, export, ground truth, hallucination, models, reels)
│   ├── model/           # Domain models
│   ├── pipeline/        # Transcription pipeline (yt-dlp + Faster-Whisper)
│   ├── repository/      # JdbcTemplate-based data access
│   ├── service/         # LLM service, pipeline orchestration, prompt loading
│   └── config/          # Async executor configuration
├── src/main/resources/
│   ├── application.properties
│   └── static/          # Dashboard UI (index.html)
├── prompts/             # Prompt templates per technique
└── pom.xml

transcription/
└── *.txt                # 40 reel transcripts used in the experiment batch

docs/
└── images/               # Chart images embedded in this README's results summary
```

> Audio files, Maven build output, and Eclipse workspace metadata are intentionally excluded from this repository (see `.gitignore`).

## Setup

1. Start MariaDB via XAMPP and import `database/masakgramprompt.sql`.
2. Start Ollama locally and pull the required models (see `LlmService.java` for exact model tags).
3. Update `application.properties` if your MySQL/MariaDB credentials or Ollama base URL differ from the defaults.
4. Run the application: `mvn spring-boot:run`
5. Open `http://localhost:8080` for the dashboard.

---

## Experiment Results Summary

*800-experiment batch | 5 models × 4 prompt techniques × 40 transcripts | RAG disabled*

### 1. Overview

This summarises the outcome of the full 800-experiment batch. All figures are computed directly from the live experiment database after every experiment was re-run, so each number reflects each experiment's final, settled state rather than an estimate.

Three things are reported: (1) overall and per-condition success/failure rates, (2) the hallucination rate measured against ground truth, and (3) a categorised breakdown of every non-clean outcome, with the exact experiment count in each category.

### 2. Methodology Note — Data Integrity

Every figure below was generated directly from SQL queries against the live database, not estimated or recalled from memory. Two integrity checks are specifically worth noting:

- **Pipeline non-interference:** the system's role between the model and the stored result is parsing and arithmetic only (JSON parsing, unit multiplication). It does not generate, infer, or substitute ingredient names, quantities, or nutrition values on the model's behalf. An earlier fallback that invented placeholder text for blank fields was identified and removed during development specifically so stored values always reflect what the model produced, including blank or zero values.
- **Cross-checking against raw output:** anomalous results (e.g. unusually high or repeated values) were checked against the model's raw, unprocessed JSON response stored alongside the parsed result. In every case checked, the anomaly was already present in the model's own raw output before any parsing or arithmetic occurred.

Every behaviour described below — including hallucinations, blank fields, and implausible nutrition figures — originates from the model's own generation, not from data handling on the application side.

### 3. Overall Outcome Breakdown (n = 800)

| Category | Count | % of 800 | Definition |
|---|---|---|---|
| Clean / fully successful | 551 | 68.9% | Valid JSON, populated recipe name, usable ingredient and nutrition data |
| NO DATA | 166 | 20.8% | Invalid JSON; zero ingredients extracted |
| Complete (blank recipe name) | 73 | 9.1% | Valid JSON with usable ingredients, but `recipe_name` left empty |
| Failed | 8 | 1.0% | No JSON returned at all, even after 3 attempts |
| Complete (weird nutrition) | 2 | 0.3% | Valid JSON, named ingredients, but all nutrition values are zero |

![Overall outcome breakdown](docs/images/01_outcome_breakdown.png)

### 4. JSON Validity Rate by Model and Technique

JSON validity — whether the model's response parsed as syntactically valid JSON — is the first-line success measure (Export Layer 3A). It does not by itself indicate that the content is accurate (see Section 5).

![JSON validity rate by model and technique](docs/images/02_json_validity.png)

Llama 3.2 3B Instruct and Qwen 2.5 3B Instruct were the most consistent across all four techniques (90–100%). MedGemma 4B and Phi-4-mini 3.8B Instruct were markedly less consistent, with Phi-4-mini's structured-output condition falling to 17.5% — the single weakest result in the dataset.

### 5. Hallucination Rate by Model and Technique

Hallucination rate measures, for every ingredient a model extracted, whether that ingredient genuinely appears in the ground truth annotation for that transcript. An ingredient not found in ground truth is counted as hallucinated.

![Hallucination rate by model and technique](docs/images/03_hallucination_rate.png)

The result is unusually uniform: every one of the 20 model × technique conditions falls within an 11-percentage-point band (66.7%–78.0%), clustered tightly around the 71.2% overall average. This was specifically checked against the possibility of a measurement artefact (e.g. a language-matching gap between predicted and ground-truth ingredient names) — a manual trace of real prediction/ground-truth pairs for one transcript confirmed the comparison logic correctly identifies real hallucinations and correctly clears genuine matches, with no discrepancy found.

The uniformity across five architecturally different models, spanning 3B to 4B parameters and including a general-purpose, a domain-adapted, and a regionally-adapted model, indicates that the roughly 70% hallucination rate is a genuine property of this extraction task at this model scale, rather than a weakness specific to any one model.

### 6. Experiment Failure and Partial-Outcome List

Each experiment that did not produce a clean, fully usable result was placed into one of four categories below. Each failed run was given up to three attempts before being recorded in its final category, to balance giving every model a fair chance to recover from a single bad generation against avoiding an unfair advantage for any one model from unlimited retries under identical conditions for all five models.

#### 6.1 Failed — no JSON returned at all (n = 8)

These experiments returned no parseable response whatsoever from the model after all three attempts — not even an empty JSON object.

| Experiment ID | Model | Technique |
|---|---|---|
| 4, 10, 21, 24 | Llama 3.2 3B Instruct | zero-shot |
| 156 | Llama 3.2 3B Instruct | structured-output |
| 191, 192, 195 | Phi-4-mini 3.8B Instruct | zero-shot |

#### 6.2 NO DATA — invalid JSON, zero ingredients (n = 166)

These experiments returned a response that failed to parse as valid JSON and produced zero ingredient records. Unlike the Failed category, some response text was returned; it simply could not be parsed into usable structure.

![NO DATA outcomes by model and technique](docs/images/04_no_data_breakdown.png)

This category is heavily concentrated in two models: Phi-4-mini 3.8B Instruct (67 of 166, 40%) and MedGemma 4B (59 of 166, 36%) account for over three-quarters of all NO DATA outcomes. Phi-4-mini's structured-output condition alone contributes 33 — the single largest concentration in the dataset, consistent with its 17.5% JSON validity rate in Section 4.

#### 6.3 Complete (partial) — weird/zero nutrition values (n = 2)

These experiments returned valid, well-formed JSON with a populated recipe name and named ingredients, but every nutrition value (calories, protein, fat, etc.) was recorded as zero, despite the model separately reporting a non-zero total elsewhere in the same response.

| Experiment ID | Model | Technique |
|---|---|---|
| 735 | MedGemma 4B | chain-of-thought |
| 788 | MedGemma 4B | structured-output |

#### 6.4 Complete (partial) — blank recipe name (n = 73)

These experiments returned valid JSON with a usable, non-empty ingredient list, but the `recipe_name` field was left as an empty string.

| Model | Technique | Count |
|---|---|---|
| Qwen 2.5 3B Instruct | chain-of-thought | 37 |
| Qwen 2.5 3B Instruct | zero-shot | 21 |
| Llama 3.2 3B Instruct | chain-of-thought | 12 |
| Phi-4-mini 3.8B Instruct | zero-shot | 3 |

This outcome is concentrated in Qwen 2.5 3B Instruct (58 of 73, 79%), almost entirely on the chain-of-thought and zero-shot techniques.

### 7. Summary

- 551 of 800 experiments (68.9%) produced a fully clean, usable result.
- 626 of 800 experiments (78.3%) produced syntactically valid JSON; the remaining 174 either failed outright (8) or returned unparseable content (166).
- Among experiments with usable ingredient data, the average hallucination rate is approximately 71%, consistent within an 11-point band across every model and prompt technique tested.
- No single prompt technique eliminated hallucination or failure; differences between techniques affected JSON validity more than ingredient accuracy.
- Phi-4-mini 3.8B Instruct and MedGemma 4B were the least reliable models for this task at this scale; Llama 3.2 3B Instruct and Qwen 2.5 3B Instruct were the most consistent at producing valid JSON, though all five models hallucinated at a similar rate once ingredients were extracted.
