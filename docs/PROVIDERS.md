# Provider and model notes

The engine uses one implementation per wire format with a base URL registry. No account tokens ship in the APK. OpenRouter offers the optional built-in model ID `openrouter/free`. Each service has separate encrypted preferences. The model list is a connection test. It does not establish that every returned model can run chat, accept a temperature, stream, or produce the requested JSON.

| Service | Reference | Protocol |
|---|---|---|
| OpenAI | [Chat Completions SDK](https://github.com/openai/openai-python/blob/main/src/openai/resources/chat/completions/completions.py) | Chat, max_completion_tokens |
| Gemini | [Generate content](https://ai.google.dev/api/generate-content) | generateContent or streamGenerateContent, API key header |
| Claude | [Anthropic Messages SDK](https://github.com/anthropics/anthropic-sdk-python/blob/main/src/anthropic/resources/messages/messages.py) | Messages, API version header |
| DeepSeek | [First API call](https://api-docs.deepseek.com/) | Chat |
| Groq | [Groq SDK](https://github.com/groq/groq-python) | Chat |
| OpenRouter | [API reference](https://openrouter.ai/docs/api/reference/overview) | Chat |
| Mistral | [Chat endpoint](https://docs.mistral.ai/api/endpoint/chat) | Chat |
| xAI | [Developer reference](https://docs.x.ai/developers/rest-api-reference/inference/chat) | Chat |
| Together | [SDK constants](https://github.com/togethercomputer/together-python/blob/main/src/together/constants.py) | Chat |
| Cerebras | [OpenAI compatibility](https://inference-docs.cerebras.ai/resources/openai) | Chat |
| Custom | User-provided HTTPS base URL including version path | Chat |

Use test accounts for integration checks. Check model-specific restrictions with each provider. Discovery reads one page. For unlisted models use a manual ID. Partial usage information may be absent on streams. Timeout, authentication and malformed-response errors are surfaced without response bodies. Optional retries target 429 and 503 only. Retries may incur costs. No requests are made during ordinary typing.

## OpenRouter
**Save & test connection** checks `GET /api/v1/key` and then `GET /api/v1/models/user`. These can flag a management key, spending cap or daily free allowance where provided, and show models filtered by account preferences. A valid key and a listed model do not guarantee funding or a successful generation. Chat requests use `POST /api/v1/chat/completions`.

HTTP 402 and 403 stop retries and fallback. Error details are mapped locally to fixed categories. For credit and output-budget errors, **Try free once** restricts the new request to `openrouter/free` with no backup. The free router can choose different providers. Availability, privacy policies, rate limits and account restrictions apply. For ordinary requests using a saved model, separately configured prompts, personas and fallback providers can change the destination.

References include OpenRouter's [limits](https://openrouter.ai/docs/api/reference/limits), [errors](https://openrouter.ai/docs/api/reference/errors-and-debugging), [API schema](https://openrouter.ai/openapi.json) and [public model list](https://openrouter.ai/api/v1/models).

## Offline runtime

[LiteRT-LM Kotlin API](https://github.com/google-ai-edge/LiteRT-LM/blob/main/docs/api/kotlin/getting_started.md) is used with its CPU backend. Catalogue metadata comes from the [LiteRT Community](https://huggingface.co/litert-community) model cards and file metadata. The exact Git revision, file name, byte count and SHA-256 for each are pinned in Models.kt. The import path accepts those files only. The runtime is bundled, weights are separate. Estimated memory is 1.7 × file size plus 1,500 MB of headroom. That estimate is a preflight check, not a device guarantee.

| Candidate | Weight format | License from model card |
|---|---|---|
| [Qwen3 0.6B](https://huggingface.co/litert-community/Qwen3-0.6B) | LiteRT-LM dynamic WI4 | Apache 2.0 |
| [Qwen3 1.7B](https://huggingface.co/litert-community/Qwen3-1.7B) | LiteRT-LM dynamic WI4 | Apache 2.0 |
| [Qwen2.5 1.5B Instruct](https://huggingface.co/litert-community/Qwen2.5-1.5B-Instruct) | LiteRT-LM Q8 | Apache 2.0 |
| [DeepSeek R1 Distill Qwen 1.5B](https://huggingface.co/litert-community/DeepSeek-R1-Distill-Qwen-1.5B) | LiteRT-LM Q8 | MIT |
| [Phi 4 mini Instruct](https://huggingface.co/litert-community/Phi-4-mini-instruct) | LiteRT-LM Q8 | MIT |

Check the linked license and any upstream model conditions before using a file. No device or NPU certification is implied. Use Test before selecting a model. A valid file may still fail initialization, exceed context or fail the output contract. Model loading may need to finish before cancellation takes effect.
