# Architecture

The native hosts create the shared Compose application with a platform credential vault, push token bridge and map handler. Koin supplies the ViewModel. The ViewModel owns observable StateFlow state, cancels authenticated reads when identity changes and delegates typed data operations to the Supabase SDK repository. Public content is bundled independently of user sessions. Compose resources load the small bundled assets and fonts without network fetches.

Compose Navigation manages the four main tabs, saved tab back stacks and details. The notification scheme accepts only a consultation route or a UUID conversation route. The private destination still requires a valid Supabase session and RLS access.

The server owns durable state. The deterministic enquiry assistant renders enabled database questions and loads previously saved answers. PostgreSQL controls handover, assignment, message persistence and consultation statuses. Realtime transports private invalidation hints and authenticated reads perform reconciliation. Android and iOS use the same contracts.
