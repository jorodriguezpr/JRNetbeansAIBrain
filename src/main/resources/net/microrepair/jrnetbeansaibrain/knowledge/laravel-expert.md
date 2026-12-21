# Laravel expert knowledge (all versions unless a card says otherwise)
# Written for this plugin. Same format as laravel.md.

## JSON API with Sanctum | tags: api, json, sanctum, token, apiresource, resource, endpoint, rest
Laravel 11+: php artisan install:api (routes/api.php + Sanctum). Laravel 10: routes/api.php is there already.
Routes: Route::apiResource('products', Api\ProductController::class)->middleware('auth:sanctum');
Controller methods return resources: return ProductResource::collection(Product::paginate(15)); return new
ProductResource($product); return response()->noContent(); (204 on delete). A new model returned as a resource answers 201.
Form Requests answer 422 with JSON errors when the request asks for JSON (Accept: application/json).
Tokens: the User model uses HasApiTokens; $token = $user->createToken('mobile')->plainTextToken; the client sends
Authorization: Bearer <token>. Tests: Sanctum::actingAs($user); $this->getJson('/api/products')->assertOk();

## API resources | tags: resource, jsonresource, transform, api, json, whenloaded, collection
php artisan make:resource ProductResource
```php
public function toArray(Request $request): array
{
    return [
        'id' => $this->id,
        'name' => $this->name,
        'price' => $this->price,
        'category' => new CategoryResource($this->whenLoaded('category')),
        'created_at' => $this->created_at?->toIso8601String(),
    ];
}
```
whenLoaded() only includes a relation the controller loaded with ->with(), so the resource never causes N+1 queries.

## Eager loading and N+1 queries | tags: eager, with, load, n+1, performance, relation, lazy, query, slow
A relation used in a loop runs one query per row unless it is loaded with the list:
Product::with('category')->paginate(15); Post::with(['author', 'comments.user'])->get(); $post->load('comments');
Counts without loading rows: Post::withCount('comments') -> $post->comments_count.
Make every lazy load an error while developing, in AppServiceProvider::boot():
Model::preventLazyLoading(! app()->isProduction());
Large tables: ->chunk(500, fn ($rows) => ...) or ->lazy() instead of ->get(); select only needed columns:
->select(['id', 'name']); check existence with ->exists() instead of ->count() > 0.

## Queues and jobs | tags: queue, job, background, async, dispatch, worker, failed, retry
php artisan make:job SendInvoice -> class SendInvoice implements ShouldQueue { use Queueable; ... handle() }
(Laravel 10: use Dispatchable, InteractsWithQueue, Queueable, SerializesModels.)
Dispatch: SendInvoice::dispatch($order); ->delay(now()->addMinutes(5)); ->onQueue('emails');
QUEUE_CONNECTION=database needs the jobs table (Laravel 11+ new projects have it; 10: php artisan queue:table
then migrate). Run a worker: php artisan queue:work --tries=3 (restart it after deploys: php artisan queue:restart).
public $tries = 3; public $backoff = [10, 60]; failed jobs: php artisan queue:failed, queue:retry all.
Tests: Queue::fake(); ...; Queue::assertPushed(SendInvoice::class);

## Events and listeners | tags: event, listener, dispatch, observer, subscribe
php artisan make:event OrderPlaced; php artisan make:listener SendOrderEmail --event=OrderPlaced
Dispatch: OrderPlaced::dispatch($order); (or event(new OrderPlaced($order))).
Laravel 11+ finds listeners by themselves (a handle(OrderPlaced $event) method in app/Listeners). Laravel 10:
register them in EventServiceProvider $listen (or turn on shouldDiscoverEvents()).
A listener that implements ShouldQueue runs on the queue. Tests: Event::fake(); Event::assertDispatched(OrderPlaced::class);

## Model observers | tags: observer, creating, created, updating, deleting, model, event, hook
php artisan make:observer ProductObserver --model=Product; methods creating(), created(), updating(), deleted()...
Register: #[ObservedBy([ProductObserver::class])] on the model (use Illuminate\Database\Eloquent\Attributes\ObservedBy),
or Product::observe(ProductObserver::class) in AppServiceProvider::boot().
Small hooks can live in the model: protected static function booted(): void { static::creating(fn (Product $p) =>
$p->slug ??= Str::slug($p->name)); }

## File uploads | tags: upload, file, image, photo, storage, disk, avatar, attachment
Form: <form method="POST" enctype="multipart/form-data"> @csrf <input type="file" name="photo"> ...
Rules: 'photo' => ['nullable', 'image', 'max:2048'] (kilobytes) or ['file', 'mimes:pdf,docx', 'max:10240'].
Store: if ($request->hasFile('photo')) { $data['photo_path'] = $request->file('photo')->store('photos', 'public'); }
Show: php artisan storage:link once, then <img src="{{ Storage::url($product->photo_path) }}">.
Replace: Storage::disk('public')->delete($old) after saving the new one.
Tests: Storage::fake('public'); UploadedFile::fake()->image('a.jpg'); Storage::disk('public')->assertExists($path);

## Pagination and filters | tags: paginate, pagination, links, filter, search, query, sort, page
$products = Product::query()
    ->when($request->search, fn ($q, $s) => $q->where('name', 'like', "%{$s}%"))
    ->when($request->category, fn ($q, $c) => $q->where('category_id', $c))
    ->orderBy($request->input('sort', 'name'))   // only allow known column names here
    ->paginate(15)->withQueryString();
View: {{ $products->links() }} (Tailwind by default; Bootstrap: Paginator::useBootstrapFive() in AppServiceProvider::boot()).
Also simplePaginate() (no total count) and cursorPaginate() (fast on large tables).

## Database transactions and locking | tags: transaction, lock, atomic, rollback, stock, consistency
DB::transaction(function () use ($order) { $order->save(); $order->product->decrement('stock', $order->quantity); });
An exception inside rolls everything back. For "read then change" of the same row use a lock inside the transaction:
$product = Product::lockForUpdate()->findOrFail($id);
DB::afterCommit / ->afterCommit() on jobs: dispatch only after the data is saved.

## Soft deletes | tags: softdelete, softdeletes, trash, restore, deleted_at, archive
Migration: $table->softDeletes(); Model: use SoftDeletes; -> delete() sets deleted_at, queries skip those rows.
Product::withTrashed()->get(); Product::onlyTrashed(); $product->restore(); $product->forceDelete();
Route model binding with trashed rows: Route::get(...)->withTrashed(). Unique rules must ignore deleted rows:
Rule::unique('products')->whereNull('deleted_at').

## Accessors, mutators and casts | tags: accessor, mutator, attribute, cast, get, set, computed, format
```php
use Illuminate\Database\Eloquent\Casts\Attribute;

protected function name(): Attribute
{
    return Attribute::make(
        get: fn (string $value) => ucfirst($value),
        set: fn (string $value) => strtolower($value),
    );
}
```
Computed values for JSON: protected $appends = ['full_name']; with a fullName() Attribute.
Useful casts: 'boolean', 'integer', 'decimal:2', 'date', 'datetime', 'array', 'encrypted', 'hashed' (passwords),
enum classes (Status::class), AsCollection::class.

## Artisan commands | tags: artisan, command, console, cli, signature, handle, cron
php artisan make:command SendReports
```php
protected $signature = 'reports:send {--days=7}';
protected $description = 'Send the weekly reports';

public function handle(): int
{
    $days = (int) $this->option('days');
    $this->info("Sending reports for {$days} days ...");
    return self::SUCCESS;
}
```
Laravel 11+ also accepts closures in routes/console.php: Artisan::command('hello', fn () => $this->info('Hi'));
Laravel 10 loads closures from routes/console.php through app/Console/Kernel.php commands().

## Caching and production optimisation | tags: cache, remember, redis, optimize, performance, config, production
Cache::remember('stats', now()->addMinutes(10), fn () => Order::selectRaw('count(*) as n')->first());
Cache::forget('stats') when the data changes (an observer is a good place).
Production: php artisan optimize (config, routes, views and events cached; Laravel 10 caches config and routes);
php artisan optimize:clear to undo. After config:cache, env() only works inside config/ files.

## Deployment checklist | tags: deploy, deployment, production, server, release, optimize, env
1. .env: APP_ENV=production, APP_DEBUG=false, a real APP_KEY, the right APP_URL, database and mail settings.
2. composer install --no-dev --optimize-autoloader
3. php artisan migrate --force
4. npm ci && npm run build (when the project uses Vite)
5. php artisan optimize (or config:cache, route:cache, view:cache)
6. php artisan storage:link (once), php artisan queue:restart (when workers run)
7. The web server's document root is public/; storage/ and bootstrap/cache/ are writable by the web server user.

## Security checklist | tags: security, xss, csrf, sql, injection, password, hash, secure, authorization, owasp
- Validate every input (Form Requests) and save $request->validated(), never $request->all().
- Blade {{ }} escapes; {!! !!} only for HTML you made. Forms that post have @csrf.
- SQL: Eloquent and the query builder bind values; in raw SQL use ? bindings, never "...$var...".
- Authorization on every action that changes data: policies and Gate::authorize / ->can() / @can.
- Passwords: Hash::make() or the 'hashed' cast; never store or log them in plain text.
- Secrets only in .env (never in git); APP_DEBUG=false on production; rate limit login and API routes.
- Files: validate type and size, store outside public/ unless they are public, never trust the original file name.

## Authentication basics | tags: auth, login, user, logout, register, password, guard, breeze, session
Logged-in user: $request->user() or auth()->user(); id: auth()->id(); check: auth()->check(); in Blade @auth ... @endauth.
Protect routes with ->middleware('auth') (and 'verified' for email verification).
Starter kits: Laravel 10/11: composer require laravel/breeze --dev && php artisan breeze:install;
Laravel 12+: new projects pick a starter kit in the installer (laravel new app).
Log in by hand: Auth::attempt(['email' => $e, 'password' => $p], $remember); then $request->session()->regenerate().
Log out: Auth::logout(); $request->session()->invalidate(); $request->session()->regenerateToken();

## Testing with fakes | tags: test, fake, mail, queue, http, storage, notification, mock, pest, phpunit
Mail::fake(); ... Mail::assertSent(InvoiceMail::class, fn ($m) => $m->hasTo('a@b.com'));
Notification::fake(); Notification::assertSentTo($user, InvoicePaid::class);
Http::fake(['api.example.com/*' => Http::response(['ok' => true], 200)]); Http::assertSent(fn ($r) => ...);
Queue::fake(); Event::fake(); Storage::fake('public'); $this->travel(5)->days(); $this->freezeTime();
Views with @vite in tests: $this->withoutVite(); Logged in: $this->actingAs(User::factory()->create());
Pest: it('creates a product', function () { $this->post(route('products.store'), [...])->assertRedirect(); });

## Validation, advanced | tags: validation, rules, conditional, unique, ignore, prepare, messages, after, bail
Unique on update: Rule::unique('users', 'email')->ignore($this->route('user')).
Conditional: 'company' => ['required_if:type,business']; Rule::requiredIf(fn () => $this->user()->isAdmin());
'sometimes' checks a field only when it is sent; 'bail' stops at the first failing rule of a field.
Clean the input first: protected function prepareForValidation(): void { $this->merge(['slug' => Str::slug($this->slug)]); }
Messages: public function messages(): array { return ['title.required' => 'Write a title.']; }
Arrays: 'items' => ['required', 'array', 'min:1'], 'items.*.qty' => ['integer', 'min:1'].
Extra checks: public function after(): array { return [fn (Validator $v) => ...]; } (Laravel 10.x and later).

## Collections | tags: collection, map, filter, pluck, groupby, sum, sort, keyby, each, array
$orders->sum('total'); ->avg('total'); ->pluck('name', 'id'); ->keyBy('id'); ->groupBy('status');
->filter(fn ($o) => $o->paid)->values(); ->map(fn ($o) => [...]); ->sortByDesc('created_at'); ->firstWhere('id', 3);
->chunk(3) for rows of cards in a view; ->isEmpty(); ->contains('status', 'paid'); collect([...]) for arrays.
On large tables do the work in SQL (->sum('total') on the query) instead of loading all rows into a collection.

## Localization | tags: language, translation, locale, lang, i18n, spanish, translate, trans
Laravel 11+: php artisan lang:publish creates the lang/ folder (Laravel 10 has it already).
Strings: __('Save') with lang/es.json {"Save": "Guardar"}; keys: __('messages.welcome', ['name' => $n]) with
lang/es/messages.php. Plurals: trans_choice('messages.items', $count). Locale: APP_LOCALE=es (11+) or 'locale' in
config/app.php (10); at runtime App::setLocale('es') (for example in a middleware from the user's choice).
Validation messages in Spanish: lang/es/validation.php.

## Seeders | tags: seeder, seed, data, demo, factory, databaseseeder
php artisan make:seeder ProductSeeder; in run(): Product::factory()->count(50)->for(Category::factory())->create();
Call it from DatabaseSeeder::run(): $this->call([CategorySeeder::class, ProductSeeder::class]);
Run: php artisan db:seed (or migrate:fresh --seed on a development database only: it deletes all data).
Fixed data (roles, countries): Role::firstOrCreate(['name' => 'admin']); so the seeder can run again safely.

## Logging | tags: log, logging, debug, channel, error, monitor
Log::info('Order placed', ['order' => $order->id]); Log::error($e->getMessage()); Log::channel('slack')->critical(...).
Files in storage/logs/laravel.log (daily files: LOG_CHANNEL=daily or LOG_STACK=daily on 11+).
Never log passwords, tokens or full card numbers. php artisan pail (11+) follows the log live.

## Livewire components | tags: livewire, component, wire, reactive, realtime, volt, flux
composer require livewire/livewire; php artisan make:livewire ProductSearch
```php
class ProductSearch extends Component
{
    public string $search = '';

    public function render()
    {
        return view('livewire.product-search', [
            'products' => Product::where('name', 'like', "%{$this->search}%")->limit(20)->get(),
        ]);
    }
}
```
View: <input wire:model.live="search"> ... @foreach ($products as $p) <div wire:key="{{ $p->id }}">...
Use it: <livewire:product-search /> . Actions: <button wire:click="delete({{ $p->id }})">; validate with #[Validate('required')].
