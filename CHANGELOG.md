# Changelog - JR NetBeans AI Brain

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
