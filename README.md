# JR NetBeans AI Brain

An AI coding agent for **Apache NetBeans 21+**, in the spirit of Claude Code: a chat window where the AI
looks through your project by itself (lists folders, finds files, searches and reads code) before it
answers. It works with **Ollama Cloud** (default model `glm-5.3-flash`), a local Ollama, the jrbtbrain
phone bridge, **Claude**, **OpenAI**, **Google Gemini**, any OpenAI-compatible server, or the Microsoft
Copilot app.

Developer: **Jose Rodriguez Arroyo** - https://microrepair.net - https://github.com/jorodriguezpr
License: Apache 2.0

## What it does

- **Tools > AI Brain** menu: open the chat, switch Chat / Plan / Agent / Laravel task mode, Laravel Expert, New
  Project with AI, AI Providers, Settings, **Help** (every feature explained, with topics and search; also the
  **Help** button in the chat) and **About** (versions, license, third-party software, "Copy details" for support).
- **Explicit modes**: **Chat** answers and changes nothing; **Plan** explores the project and writes a
  plan (findings, steps with files and commands, checks, risks) that you approve with one click
  ("Carry out this plan in Agent mode"); **Agent** does the work.
- **AI providers** (Tools > AI Brain > AI Providers, or the **AI** list in the chat): Ollama Cloud,
  Ollama (local), jrbtbrain bridge, Claude (Anthropic, with prompt caching), OpenAI, Google Gemini,
  OpenAI-compatible (LM Studio, OpenRouter, Groq, vLLM...), Copilot app bridge (experimental, Windows).
  Each has its own address, model ("Load models" lists the account's models), key source and a
  connection test. Switching provider keeps the conversation.
- **Chat window** (Window > AI Brain, `Ctrl+Alt+Shift+B`): streamed answers, the model's thinking, its
  plan as a checklist, and every step it takes ("Read routes/web.php", "Edit app/Models/Post.php",
  "Run php artisan migrate") with the result or diff one click away. File names in answers open the file.
- **Explores the whole project**: `list_dir`, `glob`, `grep`, `read_file`, `project_info`,
  `editor_state` (vendor/ and node_modules/ on request).
- **Changes the project**: `write_file`, `edit_file`, `create_folder`, `move_file`, `delete_file`,
  `run_command` (php artisan, composer, npm, tests), `open_in_editor`.
- **You stay in control** in Agent mode with the permission list: ask before every change (diff preview,
  Accept, Accept all in this chat, Reject with a note for the AI) / accept edits / accept edits and
  commands. Dangerous commands always ask.
- **New project...**: describe an application and it creates it: Laravel (Blade + JavaScript + Vite),
  Laravel with Breeze login, plain PHP or an empty folder. The skeleton is installed by the official
  tools (composer create-project, npm install), saved in a first git commit, opened in NetBeans, and then
  the agent builds the app: migrations, models, Form Requests, controllers, routes, Blade layout and
  pages, JavaScript, seed data, build and tests.
- **Detects the project type**: Laravel (exact version, Livewire, Breeze, Inertia, Sanctum, Pest...),
  Symfony, WordPress, plain PHP, Node, Maven/Gradle, Python; Vite, Tailwind, Bootstrap, Alpine, Vue, React.
- **Project notes**: a `JRBRAIN.md` (or `AGENTS.md`) in the project folder with your own rules.
- **Insert at cursor** / **Copy** on code blocks, and "Ask AI Brain about the Selection" in the editor.
- **Editor right-click > AI Brain**: Fix with AI... (the error from the clipboard or pasted), Explain,
  Add Comments, Write Tests, Optimize - on the selection or the whole file.
- **Undo these changes** after a message: every file back as it was, created files removed. Before the
  first change of a message a **git checkpoint** is saved as a stash entry (your files are not touched).
- **Saved chats** per project (Chats... in the chat window), kept in the NetBeans user folder.
- **Laravel facts**: table columns from the migrations and `.env` names (never values) go with the prompt.
- **REMEMBER notes**: the AI proposes a note, one click adds it to `JRBRAIN.md`.

- **Fix last error** (Laravel): the newest error of `storage/logs`, without its data values, goes to the AI, which fixes it.
- **Run tests**: Pest or PHPUnit; the AI can fix what fails and the tests run again until they pass (at most 5 rounds).
  It warns before tests that would erase your development database.

### Laravel task mode (guided agent)

Choose **Laravel task** in the mode list of the chat (or Tools > AI Brain > Laravel Task Mode) and describe the
change, for example "add a priority field to tasks (low, normal, high), chosen in the forms, shown in the list,
validated". It is made for small and fast models, which are not reliable as a free agent:

1. **Plan**: the AI gets the list of project files (views with the components and partials they use), the tables
   from the migrations, your project rules and a few Laravel knowledge cards, and answers with one step per file.
   The plugin checks the plan against the project (real paths, never edits a migration that exists, new migrations
   get their date, no secrets or vendor files) and shows it to you: OK or Cancel, and whether to run the tests.
2. **One file per step**: the AI writes each file with only what that step needs (the file, the files it asked to
   see, the changes made so far, the matching knowledge cards). Short files are written whole, long ones with
   SEARCH/REPLACE blocks. php -l and a Blade check run on every answer; problems go back to the AI (at most twice).
   Every change is a diff you accept or reject.
3. **Tests**: Pest or PHPUnit run at the end; failures go back to the AI for at most 2 rounds.
4. A **Run php artisan migrate** link appears when the task added a migration. **Undo** takes back the whole task.

The model is set in Settings, **Model for Laravel tasks** (empty = the chat's model, `glm-5.3-flash` by
default). When that model fails (does not answer, cannot write a usable plan, gets a file or the test fix
wrong after a retry), **If it fails, continue with** takes over for the rest of the task (empty = `kimi-k2.7-code` on
Ollama Cloud; `-` = none); the chat says when it switched. When offline, the offline model does the task (slower; use
the 7B).

**Knowledge cards**: the plugin has 57 Laravel cards (migrations, models, Form Requests, controllers, routes,
Blade forms, tests, factories, enums, policies, queues, APIs, security, and what differs in Laravel 10 to 13). Add your own in
`.jrbrain/knowledge/*.md` of the project, one card per `## Title | tags: word, word` heading; they are used before
the plugin's cards.

### Offline model

When the AI provider cannot be reached, a small model in your local Ollama can help. Install it once while you have
internet: `ollama pull qwen2.5-coder:7b` (about 4.7 GB on disk, about 5.5 GB of memory while it works). Then in Tools >
Options > Advanced > AI Brain choose **Ask me**, **Automatic** or **Off**, and press **Check**. The **Work offline** box in the
chat switches by hand.

**Without Ollama** (64-bit Windows): set **Run it with** to **Built-in runner**, choose the model and press **Install**. The
plugin downloads llama.cpp and the model once to `%LOCALAPPDATA%\JRNetbeansAIBrain`, and starts and stops them by itself.
Delete its `models` and `llama.cpp-...` folders to free the space.

It is much weaker than the online models, so it works in another way: the plugin gives it the selected code, the function
at the cursor, or the files you name, and it answers once. **Choose Agent mode to get changes** (in Ask mode it only
answers). It can change the code at the cursor, a file you name in the question (for example "add priority to the
fillable fields in app/Models/Task.php", even when it is not open), or create new files; each change is a diff you accept
or reject, and Undo works. A long file with no function at the cursor (a Blade view, a config file, up to 24,000 characters)
is given whole and the model writes only the lines to change; check the diff, the small model sometimes puts new lines
in the wrong place. Bigger files: select the part to change.
Ask for one change at a time and name the file: "in StoreTaskRequest, title max 120". It runs no commands and does no work over many files. Without a
graphics card, expect about half a minute to a minute for a short answer. Nothing goes to the internet.

### Laravel experts: work without an AI (offline)

When the chat works offline, Laravel experts built into the plugin answer first. They write the code themselves, from
the project's own files, in seconds. They need no AI model; the AI is asked only when a request names no fields (the
provider chosen in the chat's **AI:** list, or the local model while working offline; never with the AI features off). They know Laravel 10, 11, 12 and 13 and follow the project: its version (`casts()` or `$casts`,
bootstrap/app.php or the kernels), CSS framework (Tailwind, Bootstrap or none), layout, flash message, PHPUnit or Pest,
and its existing fields.

| Ask (English or Spanish) | What you get |
|---|---|
| *crud for products with name, sku unique, price decimal, stock integer default 0, category, status (draft, published; default draft)* | migration, model (casts, relations, defaults), factory, Store/Update Form Requests, controller (no N+1), routes, Blade pages (list, create, edit, detail, form) and feature tests; the related model gets its hasMany |
| *create an API for orders with ...* | the same with an API controller, JsonResource, routes/api.php and JSON tests |
| *agrega un campo prioridad (baja, normal, alta; por defecto normal) a tasks* | new migration, model, both Form Requests (or the controller's validate()), the form (a copy of one of your own fields), the list, the detail page, the factory, and the data your tests send |
| *review the project* / *revisa este archivo* | about 25 rules: SQL injection, mass assignment, CSRF, unescaped output, N+1, queries in loops, env() outside config, dd(), and what changed in Laravel 10 and 11 ($dates, `$this->authorize()`/`validate()`/`middleware()` on the Laravel 11+ base controller, string route actions, removed helpers) |
| *improve this file* / *mejora el proyecto* | the review plus its automatic fixes, as changes you accept |
| *upgrade* / *qué versión de Laravel* | the version, PHP needed, code that depends on the version, and the upgrade steps |

Every file is shown as a diff to accept, Undo takes back the whole answer, and links run the migration and the tests.
Requests the experts do not know (*explain this*, *fix the bug in ...*) go to the local model. Its prompt then gets
the knowledge cards for the project's Laravel version: 57 built-in cards, plus your own in
`.jrbrain/knowledge/*.md` (a card can say `| versions: 11+`). The experts also work online with `/expert ...` and
from Tools > AI Brain > Laravel Expert. In Laravel task mode offline they come before the slow guided agent.

### Duplicate a tab

For Blade pages whose tab bodies are `@include` files: right-click > AI Brain > **Duplicate a Tab...** (also in Tools >
AI Brain > Laravel Expert, or ask *duplicate a tab* in the chat). You pick the tab, write the new title and a prefix,
and see a preview. The plugin then writes, without any AI: a new include file with new element ids (nothing repeated),
the new tab header and pane, a copy of the JavaScript that belongs to the tab (new ids, function and variable names),
the routes only that tab uses with new URLs and names, copies of their controller methods, and the page's PHP variables
only that tab uses. Every new block is between BEGIN / END comments; every file is a diff to accept; Undo takes back
the copy.

### Duplicate a page / form

With a Blade page open: right-click > AI Brain > **Duplicate this Page / Form...** (also Tools > AI Brain > Laravel
Expert, or *duplicate this form* in the chat). Without any AI, the plugin writes a new view with new element ids, copies
of the `@include` parts only that page uses (shared layouts and parts stay shared), a copy of the route and controller
method that open the page (now opening the new one), and the routes and methods only that page uses. Ids a project
`.js` file uses keep their names. A preview with check boxes comes first; every file is a diff to accept; Undo takes
back the copy.

### Where to get the local models

Qwen2.5 Coder (Apache-2.0 license) is the model the plugin is tuned for. Use the 7B on a PC without a graphics card and
the 14B on a PC or laptop with an NVIDIA graphics card (about 11 GB of graphics memory or more).

| Model | With Ollama | The file itself (GGUF, Q4_K_M) |
|---|---|---|
| Qwen2.5 Coder 7B | [ollama.com/library/qwen2.5-coder:7b](https://ollama.com/library/qwen2.5-coder:7b): `ollama pull qwen2.5-coder:7b` | [qwen2.5-coder-7b-instruct-q4_k_m.gguf](https://huggingface.co/Qwen/Qwen2.5-Coder-7B-Instruct-GGUF/resolve/main/qwen2.5-coder-7b-instruct-q4_k_m.gguf) (4.7 GB), from [Qwen/Qwen2.5-Coder-7B-Instruct-GGUF](https://huggingface.co/Qwen/Qwen2.5-Coder-7B-Instruct-GGUF) |
| Qwen2.5 Coder 14B | [ollama.com/library/qwen2.5-coder:14b](https://ollama.com/library/qwen2.5-coder:14b): `ollama pull qwen2.5-coder:14b` | [qwen2.5-coder-14b-instruct-q4_k_m.gguf](https://huggingface.co/Qwen/Qwen2.5-Coder-14B-Instruct-GGUF/resolve/main/qwen2.5-coder-14b-instruct-q4_k_m.gguf) (9.0 GB), from [Qwen/Qwen2.5-Coder-14B-Instruct-GGUF](https://huggingface.co/Qwen/Qwen2.5-Coder-14B-Instruct-GGUF) |

With Ollama, `ollama pull` is all you need. The built-in runner downloads the 7B by itself (Install button). The GGUF
links are for a PC without internet: download the file on another machine, copy it over, and load it into Ollama with a
one-line `Modelfile` (`FROM ./qwen2.5-coder-14b-instruct-q4_k_m.gguf`, then `ollama create qwen2.5-coder:14b -f Modelfile`).

### Visual Builder: drag-and-drop Laravel pages (0.11.0)

Tools > AI Brain > **Visual Builder (Drag and Drop Laravel Pages)...** opens a page builder in the browser (on this
computer only) for the Laravel project chosen in the chat. It works without AI, also with the AI features off.

- **Parts**: forms, cards, rows/columns, tabs, about 20 field types, headings, alerts, tables, buttons, line items
  (master-detail) and Blade code; drag them onto the page and change them in the Part tab.
- **Kinds**: a page, a whole module (list with search, filters, sorting and paging; create, edit, show, delete) or a
  modal; made with **Blade or Livewire** (3 or 2); optionally also a **JSON API** with an OpenAPI file.
- **Existing pages**: open hand-written Blade views, **Laravel Aire** forms, tabs and `@include`d files (edited in place);
  wrappers it does not model are kept as written.
- **JavaScript**: the functions that run when a button or form is clicked, sent or changed are linked to the part;
  *Edit code* works on every part; *Make a function for an event* writes a part's handler in the page or a loaded `.js`.
- **Build** sends the view, controller (with validation), routes and, when asked, migration and model to the AI Brain
  window as changes you accept one by one, with Undo; **Live** writes the views at once and the *App (live)* tab shows
  the real page.
- **Words**: rules turn lists of fields and simple changes into parts; anything else goes to the **AI chosen in AI
  Brain** (any provider, or the offline model while working offline), with the privacy filter as for the chat.

Files it makes start with a `jrbuilder` marker (building again replaces only those); designs live in
`resources/builder/NAME.json`. The builder comes from JR NetBeans Pilot 0.6.0-0.10.0.

### AI features on / off (0.10.0)

Tools > Options > Advanced > AI Brain > **Turn on the AI features**. **A new installation starts with the AI features
off**: the menus show only the Laravel tools without AI (experts, generators, Generate from a Database Table, Duplicate
a Tab / Page, Laravel Docs, editor names and Ctrl+click, Form from PDF/DOCX, Run Tests), the offline model does not
start, and nothing is sent to an AI. Turn them on to get the chat, the modes, the providers, the offline model and
Alt+\ completion. An update keeps them on when the plugin already had settings.

### A second laptop's model over Bluetooth (0.9.1)

With the jrbtbrain laptop gateway, the Ollama model of another laptop answers over Bluetooth (no network): provider
**jrbtbrain laptop (local model)**, or the offline model ("Run it with: The laptop's model").

### Faster and more exact online answers (0.9.0)

- **Project context**: the AI gets the models, columns, routes and files of each request before its first step, so it
  starts working at once and does not invent names (a typical question: 1 step instead of 4, half the time).
- **Automatic check**: after the AI changes files in Agent mode, syntax, route/view names and the affected tests are
  checked, and the AI fixes what fails.
- **Templates first**: CRUD, fields, relationships, policies, factories, list tools and tests are made by templates
  without AI, also online.
- **Small edits** for long files. One fast model (glm-5.3-flash) does everything; a second one (kimi-k2.7-code) takes
  over only when a fix still fails the check.

### Code faster offline (0.8.0)

Everything here works without an AI and without the internet, unless it says otherwise:

- **Generate from a database table**: pages or a JSON API for a table that already exists in the real database
  (MySQL/MariaDB, PostgreSQL, SQL Server, SQLite), also one made outside Laravel: the model follows the table
  (`$table`, `$primaryKey`, `$timestamps`, `$keyType`), the form and rules follow the columns, and foreign keys become
  relations and selects. The structure is read with the project's own PHP and settings; no rows are read.
- **Laravel names in the editor**: completion of route, view, config, translation, component, `.env` and column names
  and validation rules in PHP and Blade files; Ctrl+click opens the controller method, view, config line or component.
  *Find Wrong Route and View Names* lists names that do not exist and fixes clear typos.
- **One-click error fixes**: *Fix the Last Laravel Error* fixes the usual errors itself (mass assignment, route/view
  typos, unknown columns and tables, missing `use`, wrong relation, `?->` for null, `@csrf` for 419, ...); unknown
  errors still go to the AI.
- **Laravel docs offline**: the official documentation of your version (downloaded once, about 3 MB) in a search
  window, and its best section in every offline answer. `/docs ...` in the chat.
- **More generators**: a relationship on both sides, search/filters/sorting/CSV export on a list page, a policy with
  permissions (Spatie roles when used), a factory and seeder from a table, feature tests for a controller.
- **Inline completion**: Alt+\ gives one suggestion of the small local model (Qwen2.5 Coder 1.5B) at the cursor, in
  1-4 seconds on a normal PC.
- **Faster local answers**: the model stays loaded and reuses what it already read, a project index finds the files a
  question is about, and *Run the tests* runs only the tests that use the changed files.

### Privacy filter: only code goes out

On by default for every provider except a local one (local Ollama with a local model, an OpenAI-compatible server on this
PC or the LAN); it can also be on for all providers, or off (Tools > Options > Advanced > AI Brain). The
chat shows "Privacy filter on/off" next to the AI list.

- Before anything is sent (your messages, what the tools read, command output, the project notes), private
  values become placeholders such as `__EMAIL_1__`: e-mail addresses, phone numbers, SSNs, card numbers,
  Medicare ids, public IP addresses, API keys, tokens and passwords, the values of personal and health
  fields (`date_of_birth`, `mrn`, `patient_id`, `subscriber_id`, `npi`, `diagnosis`, names, `address`,
  `city`, FHIR `given`/`family`...), and your own private words (Options, and per project
  `.jrbrain/private-words.txt`, one per line).
- Files that hold data cannot be read by the AI: `.env`, CSV/Excel, SQL dumps (migrations still can), logs,
  SQLite, PDFs, X12/HL7, keys, and anything in `storage/`, `logs/`, `backups/`, `dumps/`.
- The AI works with the placeholders. They are put back on this PC in the answer and in what it writes
  (files, edits, commands), so your project keeps the real values. The chat says what was replaced
  (counts only).
- It is pattern based: it lowers the risk, it is not a guarantee. A name in free text is only caught when it
  is in your private words.

### Forms from PDF and Word documents

**Tools > AI Brain > Form from PDF/DOCX...** turns a paper form (a `.pdf` or `.docx`) into a dynamic web
form in a Laravel project:

1. The plugin reads the document itself: fillable PDF fields (text, check box, radio, drop-down, signature)
   with their labels, Word form fields and content controls (text, date, drop-down, check box), blank lines
   (`Name: ______`), check boxes (`☐ Yes ☐ No`), headings and tables (a table with a header and empty rows
   becomes a repeating group, such as a medication list).
2. It drafts a form JSON by rules, and the AI (optional) refines it: field types, required fields, single or
   multiple choice, "if yes, explain" conditions (`show_if`), repeating groups, section titles. The privacy
   filter applies; use a blank form.
3. The JSON is saved as `resources/forms/<id>.json` and opened for you to check (Undo puts everything back).
4. **Create the form pages in Laravel** (once per project) installs a small runtime that renders every JSON
   in `resources/forms`: a controller, Blade views (each field type, repeating rows, signature pad), plain
   JavaScript (conditions, add/remove rows, checks before sending; no build step), validation rules built
   from the same JSON, a `form_submissions` table (answers encrypted with `APP_KEY`), and pages that list
   and show the answers (behind your login; local only when the project has no login yet). Its look follows
   the project: Tailwind, Bootstrap or a plain stylesheet.
5. **Run php artisan migrate**, then open `/forms/<id>`.

**Layout.** "Same as the document" (the default) makes the web form look like the paper one: a PDF is shown as
its pages, with each input exactly where the original box was (same size, colors and font size); a Word file is
shown as an HTML copy with its fonts, colors, spacing, numbered lists, tables (borders, shading, widths), images,
header and footer, with the inputs in its blank lines, check boxes and empty table cells. Tables of empty boxes
become repeating rows, and fields that do not apply are dimmed instead of hidden. On a phone a PDF page shrinks
like a PDF viewer. "Web form" lays the same fields out in sections that adapt to any screen.

**Customize a form.** Tools > AI Brain > **Customize a Form...** (or the link under a new form): write what you want, such as
"make the e-mail required", "show the insurance company only when they have insurance" or "add a section Vehicle with the
plate and a photo". You see the list of changes and accept or reject them. It works with the offline model too (use the 7B; the 1.5B often changes the wrong field); ask it for
one or two things at a time. On a form that looks like its document, the printed text cannot change, and new fields appear
under the document.

After that, a form is just its JSON: edit it and reload the page. The format is described in
`resources/forms/README.md`. Scanned PDFs (images only) have no text to read; OCR is not included. The
agent can also read documents with the `read_document` tool.

### Built to fail less

- A file must be read before it is changed, and must not have changed since. Edits replace exact text;
  copied line numbers and indentation differences are forgiven; ambiguous edits are refused with the
  line numbers. Line endings and BOM are kept. Open files are edited through the editor (Undo works).
- After every change `php -l`, a JSON check and a Blade directive check run; errors go back to the model.
- Tool calls written as text are recognised; broken JSON arguments are repaired; unknown tools, missing
  arguments, bad paths and invalid regexes get an explanation; repeated identical calls are stopped.
- Servers/watchers are refused; commands have no input, a timeout, and Stop kills the process tree.
- Network errors, HTTP 429 and 5xx are retried; a stalled stream is cut; long chats drop old tool output.
- The agent never leaves the project folder and never sees secret values (`.env` shows names only).

## Install

1. Build: `powershell -ExecutionPolicy Bypass -File build.ps1` (needs JDK 17+ and Maven), or take the
   `.nbm` from the GitHub release.
2. NetBeans > Tools > Plugins > Downloaded > Add Plugins... > `jrnetbeansaibrain-<version>.nbm` > Install
   (for an update: uninstall the old version first, or install over it and restart NetBeans).
3. Tools > Options > Advanced > AI Brain > **Turn on the AI features** (a new installation starts with them off),
   then Tools > AI Brain > **AI Providers...** (also in Tools > Options > Advanced > AI Brain): pick a
   provider, check its address and model, choose where its key comes from (saved in NetBeans (keyring), a
   credentials file (JSON with an `apiKey` field), its environment variable such as `OLLAMA_API_KEY`,
   `ANTHROPIC_API_KEY`, `OPENAI_API_KEY`, `GEMINI_API_KEY`, or no key), **Test connection**, then
   **Use in the chat**.

   | Provider | Address | Key |
   |---|---|---|
   | Ollama Cloud | `https://ollama.com` | ollama.com > Settings > Keys |
   | Ollama (local) | `http://127.0.0.1:11434` | none |
   | jrbtbrain bridge | `http://127.0.0.1:11435` | none (the phone holds it) |
   | Claude | `https://api.anthropic.com` | console.anthropic.com |
   | OpenAI | `https://api.openai.com/v1` | platform.openai.com |
   | Google Gemini | `https://generativelanguage.googleapis.com/v1beta/openai` | aistudio.google.com |
   | OpenAI-compatible | your server's `/v1` address | as the server needs |
   | Copilot app | path of `copilotapp.exe` | none (your Microsoft account) |
4. Tools > AI Brain > Open AI Brain Chat (or Window > AI Brain), pick the project and the mode, and ask.

## Tests

`mvn test` runs the unit tests. The live test talks to the real provider on a real project:

```
mvn test -Dtest=LiveAgentTest -Djrbrain.keyfile=<json with apiKey> -Djrbrain.project=<project folder>
mvn test -Dtest=LiveCreateTest -Djrbrain.keyfile=<json with apiKey> -Djrbrain.parent=<folder> -Djrbrain.name=<new>
mvn test -Dtest=LiveAgentTest ... -Djrbrain.api=openai -Djrbrain.work=plan   (OpenAI API, Plan mode)
mvn test -Dtest=LivePrivacyTest -Djrbrain.keyfile=<json with apiKey>          (privacy filter, real model)
mvn test -Dtest=PrivacyScanTest -Djrbrain.scan=<project folder>               (false-positive scan)
mvn test -Dtest=LiveFormRefineTest -Djrbrain.keyfile=<json with apiKey>       (forms refined by a real model)
mvn test -Dtest=LiveFormKitTest -Djrbrain.kitInto=<COPY of a Laravel project> (installs the form runtime)
```

Needs PHP, Composer, Node/npm and Git on the PATH for commands and new projects.

## Developer and license

Developed by **Jose Rodriguez Arroyo** - https://microrepair.net - https://github.com/jorodriguezpr

Copyright 2026 Jose Rodriguez Arroyo. Licensed under the **Apache License, Version 2.0**: see
[LICENSE](LICENSE) and [NOTICE](NOTICE). You may use, change and share it under the license terms.
