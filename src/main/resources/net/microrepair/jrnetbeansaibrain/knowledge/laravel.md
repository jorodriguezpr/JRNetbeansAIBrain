# Laravel knowledge for the guided agent
# Written for this plugin. One card per "## " line: "## title | tags: word, word". The plugin gives the model the few
# cards that share the most words with the task or the step. Add your own cards in .jrbrain/knowledge/*.md of a
# project, in the same format; they are used before these.

## Add a column to an existing table | tags: migration, column, add, field, alter, nullable, default
Never edit a migration that may have run. Create a new migration file database/migrations/YYYY_MM_DD_HHMMSS_add_<column>_to_<table>_table.php:
```php
<?php

use Illuminate\Database\Migrations\Migration;
use Illuminate\Database\Schema\Blueprint;
use Illuminate\Support\Facades\Schema;

return new class extends Migration
{
    public function up(): void
    {
        Schema::table('tasks', function (Blueprint $table) {
            $table->string('priority')->default('normal')->after('title');
        });
    }

    public function down(): void
    {
        Schema::table('tasks', function (Blueprint $table) {
            $table->dropColumn('priority');
        });
    }
};
```
A new column on a table with rows needs ->nullable() or ->default(...). ->after() works on MySQL/MariaDB and is ignored by SQLite and PostgreSQL. down() must undo exactly what up() did.

## Create a new table | tags: migration, table, create, model, new, foreign, relation
```php
Schema::create('comments', function (Blueprint $table) {
    $table->id();
    $table->foreignId('task_id')->constrained()->cascadeOnDelete();
    $table->text('body');
    $table->timestamps();
});
```
down(): Schema::dropIfExists('comments'). Table names are plural snake_case; foreign keys are <singular>_id. foreignId()->constrained() guesses the table from the column name.

## Column types | tags: migration, column, type, string, boolean, date, enum, decimal, json
string (255), text, integer, unsignedBigInteger, boolean, date, dateTime, timestamp, decimal('price', 10, 2), json, enum('status', ['a','b']) (prefer a string column plus validation with Rule::in or an enum class, it is easier to change later), foreignId. Modifiers: nullable(), default(x), unique(), index(), after('col'), comment('...').

## Eloquent model: fillable and casts | tags: model, fillable, casts, mass, assignment, attribute, boolean, date
Every column filled from a request with Model::create($data) or $model->update($data) must be in protected $fillable. Casts in Laravel 11+ are a method:
```php
protected function casts(): array
{
    return [
        'done' => 'boolean',
        'due_date' => 'date',
        'options' => 'array',
        'status' => TaskStatus::class,
    ];
}
```
Older apps use the property protected $casts = [...]; keep the style the file already uses.

## Eloquent relationships | tags: model, relation, relationship, belongsto, hasmany, foreign, eager
Parent: public function comments(): HasMany { return $this->hasMany(Comment::class); }
Child: public function task(): BelongsTo { return $this->belongsTo(Task::class); }
Import Illuminate\Database\Eloquent\Relations\HasMany / BelongsTo. Many to many: belongsToMany with a pivot table named in alphabetical singular order (role_user). Avoid N+1 queries in lists: Task::with('comments')->get().

## Query scopes | tags: model, scope, query, filter, where
public function scopeOpen($query) { return $query->where('done', false); } is called as Task::open(). Laravel 12 also accepts the #[Scope] attribute on a protected method; keep the style of the model.

## Form Request validation | tags: request, validation, rules, validate, required, store, update, formrequest
Validation belongs in app/Http/Requests/<Action><Model>Request.php (php artisan make:request StoreTaskRequest):
```php
public function authorize(): bool
{
    return true; // or a policy check: $this->user()->can('update', $this->route('task'))
}

public function rules(): array
{
    return [
        'title' => ['required', 'string', 'max:120'],
        'priority' => ['required', Rule::in(['low', 'normal', 'high'])],
        'due_date' => ['nullable', 'date'],
        'email' => ['required', 'email', Rule::unique('users')->ignore($this->user())],
    ];
}
```
Import Illuminate\Validation\Rule. A new field usually needs the rule in BOTH the Store and the Update request. For a new column that has a default in the migration, use ['sometimes', Rule::in([...])]: the form always sends it, and older code and tests that do not send it still work (the default is used). Use 'nullable' only when the column is nullable. The controller then uses $request->validated(), so a field without a rule is silently dropped. Custom messages: public function messages(): array.

## Validation rules list | tags: validation, rules, required, nullable, in, unique, exists, max, min, sometimes
required, nullable, sometimes (only when present), string, integer, numeric, boolean, email, date, after_or_equal:today, min:3, max:120, in:a,b (or Rule::in([...])), unique:table,column, exists:table,id, confirmed (needs <field>_confirmation), array, image, file, mimes:pdf,jpg, max:2048 (kilobytes for files), regex:/.../, Rule::enum(Status::class), required_if:field,value.

## Controller conventions | tags: controller, store, update, resource, redirect, thin
Controllers stay thin. A resource controller has index, create, store, show, edit, update, destroy. Typical store:
```php
public function store(StoreTaskRequest $request)
{
    Task::create($request->validated());

    return redirect()->route('tasks.index')->with('success', 'Task created.');
}
```
Use route model binding (update(UpdateTaskRequest $request, Task $task)), named routes, and validated() data. Do not repeat validation in the controller when a Form Request exists. JSON endpoints return response()->json([...]).

## Routes | tags: route, routes, web, resource, name, middleware, get, post
routes/web.php: Route::get('/about', fn () => view('about'))->name('about'); Route::resource('tasks', TaskController::class); Route::patch('/tasks/{task}/toggle', [TaskController::class, 'toggle'])->name('tasks.toggle'); groups: Route::middleware('auth')->group(function () { ... }); Import the controller with a use line at the top. Every route used in a view with route('name') must exist. API routes live in routes/api.php (Laravel 11+: install with php artisan install:api).

## Nested resources: comments of a task | tags: nested, child, comment, comments, route, delete, scope, belongs, scopebindings
Routes for children of a parent: Route::post('/tasks/{task}/comments', [CommentController::class, 'store'])->name('tasks.comments.store'); Route::delete('/tasks/{task}/comments/{comment}', [CommentController::class, 'destroy'])->name('tasks.comments.destroy')->scopeBindings(); scopeBindings() makes Laravel find the comment only among $task->comments(), so a comment of another task gives 404. Store through the relation: $task->comments()->create($request->validated()); (task_id is set by the relation, it does not need to be in the form). In views use route('tasks.comments.destroy', [$task, $comment]) and load the children with $task->load('comments') or $task->comments. A test should also check that a comment of another task cannot be deleted (assertNotFound).

## Blade forms | tags: view, blade, form, input, select, old, error, csrf, field
```blade
<form method="POST" action="{{ route('tasks.update', $task) }}">
    @csrf
    @method('PUT')
    <label for="priority">Priority</label>
    <select id="priority" name="priority">
        @foreach (['low' => 'Low', 'normal' => 'Normal', 'high' => 'High'] as $value => $label)
            <option value="{{ $value }}" @selected(old('priority', $task->priority ?? 'normal') === $value)>{{ $label }}</option>
        @endforeach
    </select>
    @error('priority')
        <p class="error">{{ $message }}</p>
    @enderror
</form>
```
Use old('field', $model->field ?? default) so the value stays after a validation error. @checked for checkboxes, @selected for options. Copy the HTML classes of the fields already in the same form so the new field looks the same. Keep the existing layout (@extends / <x-layout>) and sections.

## Blade views: show data | tags: view, blade, list, table, index, show, escape, display
Echo with {{ $task->title }} (escaped); {!! !!} only for trusted HTML. Loops: @foreach ($tasks as $task) ... @empty ... @endforelse with @forelse. Conditionals @if / @elseif / @else / @endif, @isset, @auth. Pagination: {{ $tasks->links() }}. Every @if, @foreach, @forelse, @section, @push, @error needs its closing directive.

## Feature tests | tags: test, tests, feature, phpunit, pest, assert, factory, refreshdatabase
tests/Feature/<Thing>Test.php:
```php
<?php

namespace Tests\Feature;

use App\Models\Task;
use Illuminate\Foundation\Testing\RefreshDatabase;
use Tests\TestCase;

class TaskPriorityTest extends TestCase
{
    use RefreshDatabase;

    public function test_a_task_is_saved_with_its_priority(): void
    {
        $response = $this->post(route('tasks.store'), ['title' => 'Buy milk', 'priority' => 'high']);

        $response->assertRedirect(route('tasks.index'));
        $this->assertDatabaseHas('tasks', ['title' => 'Buy milk', 'priority' => 'high']);
    }

    public function test_an_unknown_priority_is_refused(): void
    {
        $this->post(route('tasks.store'), ['title' => 'X', 'priority' => 'urgent'])
            ->assertSessionHasErrors('priority');
    }
}
```
If the project uses Pest (tests/Pest.php exists), write it('...', function () { ... }) tests instead. Send every field the Form Request requires. Use factories (Task::factory()->create([...])) for existing rows.

## Factories and seeders | tags: factory, seeder, fake, test, data
database/factories/TaskFactory.php definition(): return ['title' => fake()->sentence(3), 'priority' => fake()->randomElement(['low', 'normal', 'high'])]; A new required column usually needs a value in the factory too, or tests that use the factory fail.

## Enums | tags: enum, status, priority, cast, values
PHP 8.1 backed enum app/Enums/Priority.php: enum Priority: string { case Low = 'low'; case Normal = 'normal'; case High = 'high'; } Cast it in the model ('priority' => Priority::class) and validate with Rule::enum(Priority::class). For a small project, a string column with Rule::in is also fine; keep what the project already does.

## Policies and authorization | tags: policy, authorize, gate, can, auth, permission
php artisan make:policy TaskPolicy --model=Task. Methods view, create, update, delete get the user (and the model). Use $this->authorize('update', $task) in controllers, @can('update', $task) in Blade, or Gate::authorize. Laravel 11+ discovers policies by name; no AuthServiceProvider is needed.

## Laravel 11 and 12 structure | tags: kernel, middleware, bootstrap, provider, structure, version, schedule | versions: 11+
Laravel 11+ has no app/Http/Kernel.php, app/Console/Kernel.php or RouteServiceProvider. Middleware, routing and exceptions are set in bootstrap/app.php (->withMiddleware(function (Middleware $middleware) { ... })). Scheduled tasks go in routes/console.php (Schedule::command(...)->daily()). Service providers are listed in bootstrap/providers.php. Do not create the old files in a new-style app.

## Mail and notifications | tags: mail, email, notification, mailable, queue
php artisan make:mail TaskDue --markdown=mail.task-due; send with Mail::to($user)->send(new TaskDue($task)). Notifications: php artisan make:notification, $user->notify(new TaskDue($task)). Use ->queue() / ShouldQueue for slow sends. Never put SMTP passwords in code; they belong in .env.

## Security rules | tags: security, sql, xss, csrf, mass, secret, env
No request input in raw SQL: use Eloquent, the query builder or bindings (DB::select('... where id = ?', [$id])). Escape output with {{ }}. Every POST/PUT/PATCH/DELETE form has @csrf. Only $fillable fields are mass assigned; never use $guarded = [] with $request->all(). Read config with config('app.x'), not env() outside config files. Never write secrets into code or views.

## Style rules | tags: style, psr, naming, format, pint, types
PSR-12 style (Laravel Pint). Classes StudlyCase, methods camelCase, database columns snake_case, routes and views kebab or dot names (tasks.index). Add return types and parameter types. Import classes with use lines; do not write full names inline. Keep the formatting, quotes and indentation of the file you change.
