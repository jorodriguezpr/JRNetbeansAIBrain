# Changelog - JR NetBeans AI Brain

## 0.11.0 (2026-12-23)
- **Visual Builder** (Tools > AI Brain > Visual Builder): the drag-and-drop Laravel page builder of JR NetBeans Pilot
  0.6.0-0.10.0, in the browser on 127.0.0.1 with a token. Pages, whole modules (list with search, filters, sorting,
  paging; create, edit, show, delete) and modals; Blade or Livewire 3/2; optional JSON API with OpenAPI; line items;
  opens hand-written Blade views, Laravel Aire forms, tabs and `@include`d files (edited in place); JavaScript linked to
  buttons and forms, *Edit code* on every part, *Make a function for an event*. Build offers the files one by one in
  the AI Brain window with Undo; Live writes the views at once with Undo. Works with the AI features off.
- **The Laravel tools use the AI chosen in AI Brain**: the Visual Builder's words and the experts' field suggestions
  now go to the provider chosen in the chat's **AI:** list (any provider), or to the offline model while working
  offline, with the privacy filter as for the chat. Before, the experts only asked the offline model, and only while
  working offline. Nothing is asked while the AI features are off.
- Help: new topic *Visual Builder*; the experts topic says which AI they ask.

## 0.10.0 (2026-12-22)
- **AI features on / off** (Tools > Options > Advanced > AI Brain > **Turn on the AI features**). **A new installation
  starts with them off**; an update keeps them on when the plugin already had settings. While off: the menus hide the
  AI items (Chat / Plan / Agent / Laravel task mode, New Project with AI, Customize a Form, Ask about the Selection, Fix
  with AI, Work Offline / Online, AI Providers, and Explain / Add Comments / Write Tests / Optimize / Complete Here in
  the editor menu; Alt+\ does nothing), the offline model does not start (a running one stops), and every way to a
  model refuses with a clear message, so nothing is sent to an AI. The Laravel tools without AI stay (experts,
  generators, Generate from a Database Table, Duplicate a Tab / Page, Laravel Docs, editor names and Ctrl+click, Form
  from PDF/DOCX without the AI step, Run Tests); typed requests in the window go to the Laravel experts.

## 0.9.1 (2026-12-22)
- **A second laptop's local model over Bluetooth** (jrbtbrain 0.5.0 laptop gateway): new provider **jrbtbrain laptop
  (local model)** at `http://127.0.0.1:11436` (default `qwen2.5-coder:14b`), treated as local (no privacy filter, the
  local context size). It can also be the offline model: Offline model > Run it with > **The laptop's model**
  (16k context). A clear message when the laptop does not answer.

## 0.9.0 (2026-12-22)
Faster and more exact online answers (Ollama Cloud, the jrbtbrain bridge and the other providers):
- **Project context**: before the AI's first step, the models the request names with their columns, fillable fields
  and relations, their routes and views, and the current text of the files it will most likely touch (model,
  migrations, controller, form requests, views and the components they use, the editor's file, named files). Files
  shown count as read, so the AI edits them at once; unchanged files are not sent twice in a chat; data files never go
  out with the privacy filter on. Measured on a small Laravel app: a question about validation and columns went from
  4 steps / 5 tool calls / 4.4 s to 1 step / no tool calls / 2.1 s with half the tokens; a 5-file feature took 3 steps
  and 7.2 s with no read_file at all.
- **Automatic check after changes** (Agent mode): PHP/Blade/JSON syntax, route and view names that do not exist (old
  problems are not blamed on the change) and the tests of the changed files (only when they cannot touch the real
  database); the AI fixes what fails, up to 2 rounds (setting).
- **Templates first, also online**: CRUD, new field, relationship, policy, factory/seeder, list tools and controller
  tests are made by the Laravel templates without AI in Agent and Laravel task mode; the AI does only the rest of a
  longer request.
- **Small edits**: Laravel task steps change files over 6,000 characters with SEARCH/REPLACE blocks (whole file after
  two failed tries); Agent mode reminds the AI to use edit_file when it rewrites a long file for a small change.
- **One fast model, a second only after a failure**: everything uses the chat's model (glm-5.3-flash by default), also
  plans and Laravel tasks (was gpt-oss:20b). When its fix still fails the check, or a Laravel task step fails twice,
  kimi-k2.7-code takes over (setting "Model after a failure", - = never switch). Measured: glm-5.3-flash did a 5-file
  feature in 7.2 s, kimi-k2.7-code the same in 11 s, both passed the check.
- Retired Ollama Cloud models removed from the lists (qwen3-coder:480b, deepseek-v3.1, kimi-k2); added kimi-k2.7-code,
  glm-5.3 and deepseek-v4.1-flash.
- Settings: new section "Online speed and accuracy".

## 0.8.0 (2026-12-21)
Seven features to code faster offline in Laravel 10-13 apps:
- **Generate from a database table** (Tools > AI Brain > Laravel Expert): the real database's structure is read by a
  small PHP script with the project's own connection (MySQL/MariaDB, PostgreSQL, SQL Server, SQLite; tables, columns,
  primary/unique/foreign keys; no rows, no settings printed), kept until read again. Pages or a JSON API follow the
  table: `$table` (also other schemas), `$primaryKey`, `$incrementing`/`$keyType` for text keys, `$timestamps = false`,
  `SoftDeletes`, `$connection`; rules from column sizes, NULL, defaults (SQL Server/PostgreSQL defaults read) and
  unique keys; foreign keys to any column become belongsTo/hasMany and selects. No migration and no tests that would
  reset a real database. Tables no migration creates are also known to the other experts.
- **Laravel names in the editor** (PHP and Blade): completion of route names (with method, URL and controller), views,
  config keys, translation keys (PHP and JSON), Blade components, `.env` names, table columns in where()/orderBy()/
  `$request->input()`/old()/name="" and validation rules; opens by itself after the quote. Ctrl+click opens the
  controller method of a route, the view, the config/translation line or the component; a missing name says so.
  *Find Wrong Route and View Names* lists names the code uses that do not exist and fixes those with one close match.
- **Error fixer** (no AI): *Fix the Last Laravel Error* and pasted errors are fixed without an AI when known: mass
  assignment, route/view/component typos, unknown columns (MySQL, SQL Server, PostgreSQL, SQLite messages; typo or a new
  migration), missing tables (migrate or `$table`), NOT NULL columns left out of `$fillable`, missing `use`, wrong
  relation or method names, `?->` for "read property on null", `@csrf` for 419, undefined view variables, APP_KEY and
  Vite manifest. Unknown errors go to the AI as before.
- **Laravel docs offline**: Tools > AI Brain > Laravel Docs (offline) downloads github.com/laravel/docs (MIT) for the
  project's version (10.x-13.x, about 3 MB) and searches it (BM25, English and common Spanish words); the best section
  goes into the offline model's prompt and the experts' answers; `/docs ...` in the chat.
- **More generators** (Tools > AI Brain > Laravel Expert: More Generators, or `/expert ...`): relationship on both
  sides with the foreign key and the form's select; search, filters, sorting and CSV export for a list page (model
  scopes, index(), export() and route, list view); policy with Spatie permissions and a permission seeder, or owner
  checks, and the controller authorizes each action; factory + seeder from the table; feature tests for an existing
  controller's named routes.
- **Inline completion** (Alt+\ or right-click > AI Brain > Complete Here): one fill-in-the-middle suggestion of Qwen2.5
  Coder 1.5B (Ollama /api/generate with suffix, or the built-in runner's /infill in a second runner next to the chat's
  model); 1.4-3.6 s on a CPU-only PC.
- **Faster local answers**: the prompt starts with the code (Ollama and llama.cpp reuse what they already read;
  `--cache-reuse 256` for the built-in runner), the model stays loaded 15 minutes (setting), a project index (BM25,
  re-reads only changed files) picks the files when a question names none, and *Run the tests* runs only the test
  files that use the changed files (all of them after route/config/migration/composer changes).

## 0.7.0 (2026-12-20)
- **Laravel experts that work without an AI** (core/expert), used first when the chat is offline, with `/expert ...`
  and from Tools > AI Brain > Laravel Expert:
  - **CRUD / API generator**: reads the request (English or Spanish; types guessed from names: price -> decimal,
    is_active -> boolean, category -> foreign key when the table exists) and writes migration, model, factory, Form
    Requests, controller, routes, Blade pages or a JSON API, and feature tests, in the project's own style and Laravel
    version. Spanish table names get $table and route parameters. When the request names no fields, the local model
    suggests them (one short JSON answer).
  - **New fields**: migration, model, validation, form (a copy of one of the project's fields), list, detail page,
    factory, and the data the existing tests send.
  - **Reviewer**: about 25 rules (security, performance, Laravel 10/11+ changes, leftovers) with automatic fixes for
    the safe ones; re-reviews after each fix.
  - **Version check**: Laravel version, PHP needed, version-dependent code, upgrade steps.
- **Knowledge base for Laravel 10-13**: two new card files (versions, expert topics), 57 cards in all; cards can
  be limited to Laravel versions (`| versions: 11+`) and only those of the project's version are used. The offline
  model's prompt now gets the cards that fit the request (RAG); without a local model the cards answer how-to
  questions.
- **Duplicate a Page / Form** (editor right-click > AI Brain, Tools > AI Brain > Laravel Expert, or "duplicate this
  form" in the chat; online and offline, no AI): a new Blade view with new element ids, copies of the parts only that
  page includes (shared parts and layouts stay shared), the route and controller method that open the page (copied to
  open the new one), and the routes and methods only that page uses; ids used by the project's .js files are kept;
  BEGIN / END comments; preview with a check box per part and route.
- **Duplicate a Tab** (editor right-click > AI Brain, Tools > AI Brain > Laravel Expert, or "duplicate a tab" in the
  chat; online and offline, no AI): the developer picks the tab of a Blade page whose tab bodies are @include files;
  the plugin writes a new include with new element ids, the new header and pane, the tab's JavaScript (handlers and
  functions; new ids, function and variable names; shared class handlers left alone), the routes only that tab uses
  and copies of their controller methods, and the page's PHP variables only that tab uses, each between BEGIN / END
  comments, after a preview with a check box per route.
- **Help** (Tools > AI Brain > Help, the Help button in the chat, links in the chat): every feature explained in one
  page with topics, search, "Open in web browser" and the project page. **About** (Tools > AI Brain > About): version,
  developer, license, third-party software, and the versions and AI settings in use ("Copy details", no keys).
- Laravel experts: a table that does not exist gets the list of the project's tables; validation in a controller's
  shared rules() method; lists with @forelse and header arrays; a form field is copied from the closest field (same
  input type) with its own label and without the other field's help text; tests that post to URLs and $payload.
- Verified on fresh Laravel 10.50, 11.57 and 12.77 projects and a Laravel 13.43 app: the generated features pass
  their own tests and the projects' tests on every version.

## 0.6.0 (2026-12-17)
- **Laravel task mode** (guided agent): the plugin plans the task with the AI (one step per file, checked against
  the project), the AI writes one file per call with only what it needs, php -l and a Blade check run on each
  answer (problems go back at most twice), every change is asked, the tests run at the end and failures go back
  to the AI for at most 2 rounds. Undo takes back the whole task; a link runs php artisan migrate. Made for small,
  fast models: setting **Model for Laravel tasks** (empty = gpt-oss:20b on Ollama Cloud). When it fails, the
  **fallback model** (empty = glm-5.3-flash on Ollama Cloud) continues the task. Offline, the offline model does it.
  Diff markers ("+") that small models copy into code are removed; partial answers are asked again. A Form
  Request rule 'nullable' for a column that has a default (and is not nullable) becomes 'sometimes', with a note.
- **Offline: long files without a function** (Blade views, config files up to 24,000 characters) are no longer refused:
  the model gets the whole file (with the larger context) and answers with SEARCH/REPLACE blocks for the lines to change.
  The ways small models write such blocks ("<SEARCH>", "SEARCH:" with fenced code) are understood; when the lines do
  not match the file, it is asked once more.
- **Laravel knowledge cards** given to the model by the words of the task and step; project cards in
  `.jrbrain/knowledge/*.md` come first.

## 0.5.0 (2026-12-16)
- **Offline model**: when the AI provider cannot be reached (no internet, server error, plan limit), a small model in
  your local Ollama (default `qwen2.5-coder:7b`) can answer. Tools > Options > Advanced > AI Brain: **Ask me** (default),
  **Automatic** or **Off**; also the **Work offline** box in the chat and Tools > AI Brain. A small model is not reliable
  as an agent, so the plugin finds the code itself (the selection, the function at the cursor, the files or classes the
  question names, or the best matches), asks once, and shows each proposed change as a diff, always with Accept or
  Reject. It runs no commands. An orange OFFLINE label shows when it is in use; the provider is used again when the
  connection is back, and the model then leaves the memory. Cloud models of Ollama are refused as the offline model.
  In Agent mode it also changes the files the question names (when they fit complete in its prompt) and the App classes
  they use that the request is about (for example the Form Request of a controller). When the model only describes a
  change, it is asked once more to write the code; in Ask mode a note says to choose Agent to get changes.
- **Built-in runner**: the offline model also works without Ollama. Choose it in the settings and press **Install** once:
  it downloads the official llama.cpp server (27 MB) and Qwen2.5 Coder 7B (4.7 GB) or 1.5B (1.1 GB), checks them by
  SHA-256, and continues an interrupted download. It starts with the first offline question, listens only on this PC, and
  ends after 5 idle minutes or with NetBeans. A 7B model that Ollama already has is used without downloading it again.
  Windows 64-bit; it uses the processor only.
- **Customize a form** (Tools > AI Brain, and a link after a form is made): say in plain words what to change in a form
  from PDF/DOCX - required fields, labels, hints, types, choices, conditions, order, new fields and sections, and on a PDF
  page the size, color and position of an input. The AI only names the changes; the plugin checks and makes them, shows
  them for you to accept, and Undo works. It also works with the offline model.
- **Fix last error** (Laravel): reads the newest error in `storage/logs/laravel*.log`, takes out SQL values, call
  arguments and the log context, shows you the text, and the AI finds the cause and fixes it.
- **Run tests**: runs Pest or PHPUnit and lists the failures; **Fix the failing tests** lets the AI fix the code and runs
  them again, up to 5 rounds, until they pass, nothing changes, or you stop it. It warns first when the tests would erase
  your development database (RefreshDatabase without a separate DB_DATABASE, or a cached configuration); the AI's own
  test commands get the same check.
- Local Ollama as the provider: waits up to 15 minutes for the first word instead of 60 seconds; asks for a set context
  (16384 tokens, in the settings) and fits long chats in it without losing the saved conversation.
- Stop works at once while a model is still reading the prompt.

## 0.4.0 (2026-12-11)
- **Privacy filter: only code goes out.** On by default for every provider except a local one (local
  Ollama, an OpenAI-compatible server on this PC or the LAN); it can also be on for all or off
  (Tools > Options > Advanced > AI Brain). Before anything is sent (system prompt, your messages, what
  the tools read, command output), e-mail addresses, phone numbers, SSNs, card numbers, Medicare ids,
  public IP addresses, API keys, tokens, passwords and the values of personal/health fields
  (`date_of_birth`, `mrn`, `patient_id`, names, `address`, FHIR `given`/`family`...) become placeholders
  such as `__EMAIL_1__`, plus your private words (Options, and per project `.jrbrain/private-words.txt`).
  Data files (CSV/Excel, SQL dumps, logs, SQLite, X12/HL7, keys, `storage/`, `backups/`...) cannot be read.
  The AI works with the placeholders; they are put back on this PC in the answer and in the files and
  commands it writes, so your project keeps the real values. The chat says what was replaced (counts,
  never values) and shows "Privacy filter on/off" next to the AI list. Pattern based: it lowers the
  risk, it is not a guarantee.
- Privacy filter: a cloud model used through the local Ollama (`glm-5.3-flash:cloud`) is now filtered like any other
  cloud provider, also under another name (the plugin asks Ollama where the model runs).
- **Undo these changes**: after a message that changed files, one click puts every file back, deletes the
  files and folders it created and reverses moves. Files you changed afterwards are left alone. Commands
  it ran (migrations, installs) are not undone; the link says so.
- **Git checkpoint**: before the AI's first change of a message, the project's state is saved as a git
  stash entry without touching your files (`git stash list`, "AI Brain checkpoint ...").
- **Editor right-click > AI Brain**: Ask about the Selection, **Fix with AI...** (paste the error or take it
  from the clipboard; the AI reads the files it names, fixes and checks), **Explain** (Chat mode),
  **Add Comments**, **Write Tests**, **Optimize** (Agent mode) - on the selection or the whole file.
- **Saved chats**: every chat is saved per project in the NetBeans user folder (not in the project);
  **Chats...** in the chat window reopens one to continue it, or deletes it.
- **Laravel facts** in the prompt: the table columns built from the migrations and the `.env` setting
  names (never values), so the agent needs fewer tool calls. Optional: `php artisan route:list` (off by
  default because it starts the application).
- **REMEMBER notes**: the AI may end an answer with `REMEMBER: ...`; one click adds it to the project
  notes (`JRBRAIN.md`, created when missing), which every new chat reads.
- **Form from PDF/DOCX** (Tools > AI Brain): turns paper forms into dynamic Laravel forms. Reads fillable
  PDF fields (Apache PDFBox, bundled), printed PDFs (blank lines, `[ ]` boxes), Word form fields, content
  controls, blank lines, check boxes and tables; drafts a `jrbrain-form/1` JSON by rules; the AI refines it
  (types, required, single/multiple choice, `show_if` conditions, repeating groups); saved as
  `resources/forms/<id>.json` for review. One click installs the runtime into the project: controller,
  Blade views for every field type (repeating rows, signature pad, file upload), plain JavaScript (conditions,
  rows, checks; no build step), server validation from the same JSON (hidden fields excluded, empty rows
  dropped), `form_submissions` table with answers encrypted with APP_KEY, submission list and detail pages
  (login, or local only), Tailwind / Bootstrap / plain look. Then Run php artisan migrate and Open the form.
  Tested on Laravel 13 with PHPUnit and headless Chrome.
- **Same as the document** layout (the default): the web form looks like the original. PDF: the pages as
  images (fill-in boxes removed) with every input placed exactly on its box, with the box's colors, border, font
  size and alignment; radio buttons per option; list boxes; comb fields; printed blanks and `[ ]` boxes placed
  from the text positions. Word: an HTML copy with the document's styles (fonts, sizes, colors, bold/italic/
  underline, highlight, spacing, indents, alignment), numbered and bulleted lists, tables (column widths, borders,
  shading, merged cells, header row style), images, header and footer, page width and margins, with inputs in
  the blank lines, check boxes and empty cells. The AI only improves names, labels, types, required fields and
  conditions; every field keeps its place. Fields that do not apply are dimmed, not hidden.
- PDF: rows of fillable boxes laid out as a table (a medication list) are read as one repeating group, with
  their column titles.
- A trailing `*` in a label marks the field required (and is removed from the label).
- Form kit 2 (update the form pages once): document layout views, CSS and JavaScript.
- New agent tool `read_document`: a PDF or Word document as an outline plus a draft form JSON.
- Options page scrolls; new sections "Privacy filter" and "Changes, chats and project facts".

## 0.3.0 (2026-11-24)
- Explicit modes in the chat and in Tools > AI Brain: **Chat** (answers, no changes), **Plan** (explores
  and writes a plan: goal, findings, steps with files and commands, checks, risks; then one click
  "Carry out this plan in Agent mode"), **Agent** (does the work; the permission list applies here).
- **Tools > AI Brain** menu: Open AI Brain Chat, Chat / Plan / Agent Mode, New Project with AI,
  Ask AI Brain about the Selection, AI Providers, Settings.
- **AI providers** form (Tools > AI Brain > AI Providers, and Tools > Options > Advanced > AI Brain):
  Ollama Cloud, Ollama (local), jrbtbrain bridge, Claude (Anthropic Messages API, prompt caching on the
  system prompt, tools and newest message), OpenAI, Google Gemini (OpenAI-compatible API),
  OpenAI-compatible servers, and the Copilot app bridge (experimental: UI Automation of the Microsoft
  Copilot app, tools as JSON blocks). Per provider: address, model with "Load models", key source
  (keyring, credentials file, environment variable, none), Test connection, Use in the chat.
- **AI** list in the chat to switch provider/model at any time; the conversation continues.
- Every tool call now has an id (needed by Claude and OpenAI); local Ollama models without thinking
  are retried without it; OpenAI reasoning models get no temperature; servers that refuse
  `stream_options` or `temperature` are retried without them.
- Your 0.1/0.2 Ollama Cloud settings and saved key keep working.

## 0.2.0 (2026-11-24)
- The agent now changes the project: `write_file`, `edit_file` (exact-text replace), `create_folder`,
  `move_file`, `delete_file`, `run_command` (artisan, composer, npm, tests), `open_in_editor`, and `plan`
  (a checklist shown in the chat).
- Permission modes (the Mode list in the chat): read only; ask before every change (diff preview with
  Accept / Accept all in this chat / Reject + a note for the AI); accept edits; accept edits and commands.
  Dangerous commands (git reset/push, migrate:fresh, db:wipe, rm/del, --force...) always ask.
- Safer edits: a file must be read before it is changed and must not have changed since; line numbers
  copied from read_file and indentation differences are forgiven; an ambiguous edit is refused with the
  line numbers; CRLF and BOM are kept. Files open in the editor are changed through the editor (one undo
  step, unsaved typing kept) and saved.
- Checks after every change: `php -l` for PHP, JSON parse, Blade directive balance; the result goes back
  to the model so it fixes its own mistakes.
- Servers and watchers (artisan serve, npm run dev) are refused with a hint; commands get no input, run
  with a timeout and are stopped by the Stop button (whole process tree).
- **New project...**: create a whole application from a description. Templates: Laravel (Blade +
  JavaScript + Vite), Laravel with Breeze login, plain PHP, empty folder. The plugin installs the skeleton
  (composer create-project, npm install), writes the NetBeans PHP project, makes a first git commit,
  opens the project in NetBeans, then the agent builds the application (up to 150 steps).
- Whole-project navigation: glob/grep can include vendor/ and node_modules/; file names in answers are
  links that open the file at the line.
- Paths with stray spaces or invalid characters are refused.

## 0.1.0 (2026-11-24)
- Chat window (Window > AI Brain, Ctrl+Alt+Shift+B) with streamed answers, thinking and tool steps.
- Ollama chat API client with native tool calling, retries and a stall watchdog. Default Ollama Cloud
  and `glm-5.3-flash`. API key from the NetBeans keyring, a credentials file or `OLLAMA_API_KEY`.
- Agent loop with read-only tools: list_dir, glob, grep, read_file, project_info, editor_state.
- Project detection (Laravel, Symfony, WordPress, PHP, Node, Maven, Gradle, Python) and Laravel rules.
- JRBRAIN.md / AGENTS.md project notes.
- Insert at cursor / Copy on code blocks; "Ask AI Brain about the Selection" in the editor menu.

## Planned
- Conversation compression by summary, saved chats, model switch per question, test-driven fix loop.
