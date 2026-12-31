# Aura AI Privacy Policy

**Effective date:** December 28, 2026  
**Document version:** 1.0

## 1. Introduction

Aura AI is an Android AI assistant published under the Aura AI name by Shabaz Alam. This policy describes the data handling visible in the supplied Aura AI 1.0 Android application source. Some features operate only when you choose and configure them. This policy does not replace the privacy policies of Google, Firebase, AI providers, search services, GitHub, Telegram, or any server you connect.

## 2. Information the app handles

When you sign in with Google, Firebase Authentication supplies the app with your Firebase user ID and available Google profile details, such as email address, display name, and profile photo URL. The app keeps an account profile on the device and synchronizes permitted profile fields to Firebase Realtime Database. The cloud profile can also contain account role and status, AI-access controls, token limits, and sign-in timestamps; authoritative account and wallet fields are changed only by trusted server operations.

For signed-in AI use, the app sends operational usage records to Firebase Realtime Database. The records can include the user ID, available email, provider and model names, input/output and cached token counts, request status, error category or HTTP status when available, task label when available, duration when available, and timestamps. Daily token totals and request counts are also kept. The usage records do not include prompt or response text. Firebase and other service operators may create their own service logs under their policies.

## 3. Information you provide

The app stores chats, prompts, responses, session titles, model-usage details, saved memories, snippets, project/workspace metadata, and selected images or file references in the app's local Room database and app-private files. Files in a workspace may remain in the location you selected through Android's document or storage access flows. The app can read or edit those files only as permitted by the access you grant and the feature you use.

You may also provide API keys, custom provider URLs and headers, GitHub credentials, MCP server configurations and credentials, a Telegram bot connection, voice-provider credentials, search-provider keys, and other settings. Do not submit information you do not have permission to use.

## 4. AI conversations

When you ask an AI provider for a response, the app may send your prompt and the conversation history or other context needed for that request. Depending on the feature and your choices, that context can include selected file contents, code, images, audio transcripts, tool results, or project information. The selected provider processes that information under its own terms and privacy policy.

Conversation content is stored locally by the app; the app's Realtime Database usage-event path stores usage metadata rather than prompt text. If you enable the Provider Debug Console, it can record request/response traces locally. Capturing request or response bodies is a separate setting, is off unless enabled, and can expose sensitive content in local debug records. Clear those records from the debug console when no longer needed.

## 5. AI model providers

The app includes integrations for OpenAI (including its Responses API and ChatGPT account connection), OpenRouter, Anthropic, Google Gemini, Groq, DeepSeek, Together, Mistral, and A2Agent. It also supports custom OpenAI-compatible endpoints and local or self-hosted endpoints such as Ollama and LM Studio. The provider you configure receives only requests routed to it, but a configured fallback or routing rule may send a request to another provider you selected.

Local models can run on your device. A local or self-hosted endpoint may still be reached over a network if you configure it that way; check the endpoint before sending private information.

## 6. API keys and custom providers

Provider API keys and several other credentials are stored in Android EncryptedSharedPreferences using a master key managed by Android Keystore. This is an at-rest safeguard for those stored values; it does not encrypt every app database or file, and it is not a guarantee against a compromised or unlocked device. Provider names, models, URLs, and other non-secret settings are stored separately.

The app sends a provider key to the endpoint for which you configured it, as required to authenticate requests. A custom endpoint and custom request headers are controlled by you. The app does not intentionally upload provider keys to its Firebase profile or usage collections.

MCP server definitions are stored in an app-private JSON file. The file is integrity-checked with an Android Keystore-backed HMAC, but the server configuration itself is not encrypted by that mechanism. MCP OAuth tokens are stored separately in the app's encrypted credential store. If you use GitHub command-line features in the app's Linux environment, the GitHub token may also be materialized in that environment for the command-line tools. Treat the device and any configured endpoint as sensitive.

## 7. Firebase and other services

The Android source integrates Firebase Authentication for Google sign-in and Firebase Realtime Database for account profiles, wallets, usage records, notifications, appeals, diagnostics, announcements and administrative data. Firebase Storage is used for support attachments. The build does not include Firebase Analytics or Firebase Crashlytics integrations. The source contains no advertising SDK integration.

Other optional network services include:

- **AI and model catalogs:** the AI providers listed above, custom endpoints, and models.dev for model-catalog information.
- **Search and page reading:** Brave Search, Tavily, Serper, Linkup, Exa, Jina, LangSearch, SerpApi, Firecrawl, and Marginalia; the keyless search option can query public DuckDuckGo, Bing, Brave, or Google result pages.
- **Voice:** OpenAI, Groq, ElevenLabs, Deepgram, Cartesia, AssemblyAI, Microsoft's Edge Read Aloud service, and user-configured voice endpoints.
- **Other user-selected integrations:** GitHub APIs and repositories, Hugging Face model search/download endpoints, Telegram's Bot API when you pair a bot, and MCP servers that you configure.

The particular services involved depend on the feature, provider, server, and settings you choose.

## 8. Why information is used

The app uses local information to provide chat history, workspaces, model settings, memories, backups, and other requested features. Firebase account and usage data supports sign-in, account status and access controls, token limits, usage displays, and administrative operations. Information is sent to selected providers or integrations only to perform the feature you invoke or configure.

## 9. Storage and security

Chats and other app data are stored in the local Room database or app-private files. The app does not encrypt the entire Room database with a database-encryption layer. Android app sandboxing and device security settings provide the platform boundary; they do not protect data from someone with access to an unlocked device or a compromised operating system.

Android backup is enabled. The supplied backup rules exclude the API-key preferences, MCP server configuration, Linux toolchain data, and certain other sensitive/configuration files from system cloud backups and device transfers. Other eligible app data, including the local chat database, may be included according to Android and your device/account backup settings. The chat-export feature writes selected chats, images, memories, snippets and usage data to a file location you choose; treat that export as sensitive. The settings-backup feature offers password-based encryption.

The app can connect to user-configured endpoints, including local HTTP endpoints. Check the endpoint and network before sending sensitive content. No security method can guarantee absolute security.

## 10. Sharing

Information can be shared with:

- Firebase/Google for authentication, profile synchronization, usage accounting, and administrative controls described above.
- The AI, search, voice, or page-reading provider selected for a request.
- GitHub when you use GitHub sign-in, repository browsing, or Git operations.
- A Telegram bot service when you explicitly pair and use a bot.
- MCP servers or custom endpoints you add, when the app calls their tools.
- Android backup/export destinations you choose.

The app's admin screens can display account profile and operational usage data to accounts authorized by the RTDB rules and trusted Cloud Functions included with the source. Administrators do not receive chat prompt text through the usage-event fields described above, but can receive details you share through other features.

## 11. Retention

Local chats and files remain until you delete them, clear app data, uninstall the app, or otherwise remove them. A backup or exported file can remain in the destination you selected after deletion from the app.

The client code has no fixed automatic retention period for Realtime Database usage events or audit records. Firebase-side retention settings and any backups are controlled outside the Android source and were not available for verification. Administrative data deletion is limited by the current application implementation; it does not delete the Firebase Authentication account or all related records unless explicitly handled by a trusted server operation.

## 12. Account deletion

Aura AI does not currently provide an in-app self-service account-deletion flow. Email **mrshabazalam123@gmail.com** to request deletion of your account data. A person with administrator access must process the request. Firebase Authentication deletion and any remaining cloud records require separate administrative work unless a trusted server operation explicitly covers them. No automatic completion time is implemented in the app.

## 13. Your choices and rights

You can choose or change providers, use local models where available, remove saved keys, disconnect integrations, delete chats, clear local app data, and turn off debug capture. You can sign out of the Aura account from the profile screen. You may contact the address above to request access, correction, or deletion of cloud account information. Applicable privacy rights depend on your location; the app does not implement a dedicated in-app rights-request workflow.

## 14. Children's privacy

Aura AI is not directed to children under 13. The app does not implement age verification or a parental-consent flow. Do not use the app if you are under 13, and do not provide personal information about a child through the app.

## 15. International processing

Firebase's processing region is not specified in the supplied Android configuration. AI, search, voice, GitHub, Telegram, model-catalog, and custom services may process requests in countries different from yours. The location and safeguards depend on each service and endpoint you select; review that service's terms and privacy information.

## 16. Policy updates

We will update the effective date and version when this policy changes and include the updated document in the app. The current code does not implement a dedicated privacy-policy change alert or consent flow. Review this page periodically and before using updated features.

## 17. Contact

For privacy questions or account-data requests, contact **mrshabazalam123@gmail.com**.
