# Laravel version knowledge (10, 11, 12, 13)
# Written for this plugin. "| versions: 11+" gives a card only to projects of those Laravel versions; the plugin reads
# the version from composer.lock. "10" = only 10, "10-12" = 10 to 12, "11+" = 11 and later.

## Laravel 10 project structure | tags: kernel, middleware, structure, version, provider, schedule, handler, laravel10 | versions: 10
Laravel 10 needs PHP 8.1 or newer.
- Middleware: app/Http/Kernel.php. Global ones in $middleware, groups in $middlewareGroups ('web', 'api'), aliases in
  $middlewareAliases (it was $routeMiddleware before Laravel 10).
- Scheduled tasks: app/Console/Kernel.php, method schedule(Schedule $schedule): $schedule->command('report:send')->daily();
- Exceptions: app/Exceptions/Handler.php, method register(): $this->reportable(fn (Throwable $e) => ...);
- Routes: app/Providers/RouteServiceProvider.php loads routes/web.php and routes/api.php (prefix /api, 'api' group)
  and defines the rate limiters in configureRateLimiting().
- Service providers are listed in config/app.php, 'providers'.
- The base controller app/Http/Controllers/Controller.php uses AuthorizesRequests and ValidatesRequests, so
  $this->authorize() and $this->validate() work.
- Models: casts in the protected $casts property. The $dates property was removed in Laravel 10: use 'datetime' casts.

## Laravel 11+ project structure | tags: bootstrap, middleware, structure, version, provider, schedule, exceptions, kernel, laravel11 | versions: 11+
Laravel 11 removed the kernels; new projects are configured in bootstrap/app.php:
```php
return Application::configure(basePath: dirname(__DIR__))
    ->withRouting(
        web: __DIR__.'/../routes/web.php',
        commands: __DIR__.'/../routes/console.php',
        health: '/up',
    )
    ->withMiddleware(function (Middleware $middleware) {
        $middleware->alias(['admin' => \App\Http\Middleware\EnsureUserIsAdmin::class]);
        $middleware->web(append: [\App\Http\Middleware\SetLocale::class]);
    })
    ->withExceptions(function (Exceptions $exceptions) {
        //
    })->create();
```
- Scheduled tasks: routes/console.php: Schedule::command('report:send')->daily(); (use Illuminate\Support\Facades\Schedule).
- Service providers: bootstrap/providers.php (php artisan make:provider adds them there).
- No routes/api.php by default: php artisan install:api creates it, adds Sanctum and registers it.
- Broadcasting: php artisan install:broadcasting. Config files are fewer: php artisan config:publish copies one.
- The base controller is an empty abstract class: no $this->authorize(), $this->validate() or $this->middleware().
  Use Gate::authorize(), $request->validate() and the HasMiddleware interface (or route middleware).
- Models: casts in a protected function casts(): array method (the $casts property still works).
- New projects use SQLite and the database queue, session and cache drivers by default.
- Projects upgraded from 10 may keep their old kernels and providers: both structures work in 11+.

## Laravel 12 changes | tags: laravel12, version, starter, kit, uuid, carbon, svg, upgrade | versions: 12+
Laravel 12 (February 2025) is a small upgrade from 11: same structure (bootstrap/app.php), PHP 8.2 or newer.
- New starter kits for new projects: React, Vue or Livewire (Flux UI), optionally with WorkOS AuthKit. Breeze and
  Jetstream are not updated for new projects any more; projects that use them keep working.
- Carbon 3 only (Carbon 2 is no longer supported).
- HasUuids makes ordered UUIDv7 keys; the HasVersion4Uuids trait keeps the old UUIDv4 behaviour.
- The 'image' validation rule no longer accepts SVG; use 'image:allow_svg' to allow it.
- Local scopes may use the #[Scope] attribute on a protected method instead of the "scope" prefix.

## Laravel 13 | tags: laravel13, version, upgrade, php | versions: 13+
Laravel 13 (2026) needs PHP 8.3 or newer and keeps the Laravel 11/12 structure (bootstrap/app.php, routes/console.php,
casts() method, slim base controller). Code written the Laravel 11/12 way works. Before upgrading a project, read the
official upgrade guide (laravel.com/docs/13.x/upgrade) and update first-party packages (Sanctum, Breeze, Livewire,
Pest) to versions that support 13.

## Upgrade Laravel 10 to 11 | tags: upgrade, migrate, version, laravel11, composer, update | versions: 10
1. PHP 8.2+. In composer.json: "laravel/framework": "^11.0", "nunomaduro/collision": "^8.1", "laravel/sanctum":
   "^4.0" and "laravel/passport": "^12.0" if used (they now publish their migrations: php artisan vendor:publish).
2. composer update, then php artisan test.
3. Changing a column with ->change() must repeat every modifier it keeps (nullable, default, comment...); the
   doctrine/dbal package is no longer used.
4. Rate limiters: the decay is in seconds (RateLimiter::hit($key, decaySeconds: 60)).
5. The new slim structure is optional: the old app/Http/Kernel.php, Console/Kernel.php and providers keep working.
   Move to bootstrap/app.php only when you want to.

## Upgrade Laravel 11 to 12 | tags: upgrade, migrate, version, laravel12, composer, update | versions: 11
1. In composer.json: "laravel/framework": "^12.0", "nesbot/carbon": "^3.0" if it is listed; update first-party
   packages to their Laravel 12 versions.
2. composer update, then php artisan test.
3. Check: HasUuids now makes UUIDv7 (use HasVersion4Uuids to keep v4); the 'image' rule rejects SVG unless
   'image:allow_svg'.

## Upgrade Laravel 12 to 13 | tags: upgrade, migrate, version, laravel13, composer, update | versions: 12
1. PHP 8.3+. In composer.json: "laravel/framework": "^13.0"; update first-party packages (Sanctum, Livewire, Pest,
   PHPUnit) to versions that support Laravel 13.
2. composer update, then php artisan test.
3. Follow the official upgrade guide (laravel.com/docs/13.x/upgrade) for the changes that apply to your code.

## Middleware | tags: middleware, alias, admin, auth, guard, kernel, handle
A middleware class: php artisan make:middleware EnsureUserIsAdmin
```php
public function handle(Request $request, Closure $next): Response
{
    if (! $request->user()?->is_admin) {
        abort(403);
    }

    return $next($request);
}
```
Use it on routes: Route::middleware(['auth', 'admin'])->group(function () { ... });
Register the alias: Laravel 10 in app/Http/Kernel.php $middlewareAliases; Laravel 11+ in bootstrap/app.php
->withMiddleware(fn (Middleware $m) => $m->alias(['admin' => EnsureUserIsAdmin::class])).

## Controller middleware in Laravel 11+ | tags: controller, middleware, hasmiddleware, constructor, auth | versions: 11+
```php
use Illuminate\Routing\Controllers\HasMiddleware;
use Illuminate\Routing\Controllers\Middleware;

class PostController extends Controller implements HasMiddleware
{
    public static function middleware(): array
    {
        return [
            'auth',
            new Middleware('verified', except: ['index', 'show']),
        ];
    }
}
```
$this->middleware() in a constructor only works when the base controller extends Illuminate\Routing\Controller.

## Scheduling tasks | tags: schedule, cron, scheduler, daily, command, task
Laravel 10: app/Console/Kernel.php schedule(): $schedule->command('emails:send')->dailyAt('08:00');
Laravel 11+: routes/console.php: Schedule::command('emails:send')->dailyAt('08:00');
Also ->everyFiveMinutes(), ->hourly(), ->weekly(), ->withoutOverlapping(), ->onOneServer(), ->call(fn () => ...).
The server runs one cron line: * * * * * cd /path && php artisan schedule:run >> /dev/null 2>&1
List them with php artisan schedule:list; run once with php artisan schedule:run.

## Exceptions and error pages | tags: exception, error, handler, render, report, 404, json, page
Laravel 10: app/Exceptions/Handler.php register(): $this->renderable(function (NotFoundHttpException $e, Request $r) {...});
Laravel 11+: bootstrap/app.php ->withExceptions(function (Exceptions $exceptions) {
    $exceptions->render(function (NotFoundHttpException $e, Request $request) {
        if ($request->is('api/*')) { return response()->json(['message' => 'Not found.'], 404); }
    });
});
Custom error pages: resources/views/errors/404.blade.php, 500.blade.php (php artisan vendor:publish --tag=laravel-errors).
report($e) logs an exception without stopping; abort(403) / abort_if($cond, 404) stop with an HTTP error.

## Service providers and bindings | tags: provider, service, container, bind, singleton, boot, register
register(): bindings only: $this->app->singleton(PaymentGateway::class, fn () => new StripeGateway(config('services.stripe.secret')));
boot(): everything that needs other services (Gate::define, View::composer, Model::preventLazyLoading...).
Laravel 10: list new providers in config/app.php 'providers'. Laravel 11+: bootstrap/providers.php (make:provider adds them).
Type-hint the interface in a constructor or method and Laravel injects the bound class.

## Rate limiting | tags: rate, limit, throttle, ratelimiter, api, login, brute
Define limiters: Laravel 10 in RouteServiceProvider::configureRateLimiting(); Laravel 11+ in AppServiceProvider::boot():
RateLimiter::for('api', fn (Request $request) => Limit::perMinute(60)->by($request->user()?->id ?: $request->ip()));
Use them: Route::middleware('throttle:api') or ->middleware('throttle:10,1') (10 per minute).
For login forms: RateLimiter::tooManyAttempts($key, 5) / RateLimiter::hit($key) / RateLimiter::clear($key).
