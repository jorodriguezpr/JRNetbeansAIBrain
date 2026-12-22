// JR NetBeans AI Brain (JRNetbeansAIBrain)
// Copyright 2026 Jose Rodriguez Arroyo
// Developer: Jose Rodriguez Arroyo - https://microrepair.net
// Project: https://github.com/jorodriguezpr/JRNetbeansAIBrain
//
// Licensed under the Apache License, Version 2.0 (the "License");
// you may not use this file except in compliance with the License.
// You may obtain a copy of the License at
//
//     http://www.apache.org/licenses/LICENSE-2.0
//
// Unless required by applicable law or agreed to in writing, software
// distributed under the License is distributed on an "AS IS" BASIS,
// WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
// See the License for the specific language governing permissions and
// limitations under the License.
//
// SPDX-License-Identifier: Apache-2.0
package net.microrepair.jrnetbeansaibrain;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.prefs.Preferences;
import net.microrepair.jrnetbeansaibrain.core.ChatClient;
import net.microrepair.jrnetbeansaibrain.core.Json;
import net.microrepair.jrnetbeansaibrain.core.Provider;
import org.netbeans.api.keyring.Keyring;
import org.openide.util.NbPreferences;

/**
 * Settings (Tools &gt; AI Brain &gt; AI Providers, and Tools &gt; Options &gt; Advanced &gt; AI Brain),
 * kept in the NetBeans user folder. Each provider has its own address, model and key source.
 * API keys are never stored in these settings: they come from the NetBeans keyring, from a JSON
 * credentials file the developer already has, or from an environment variable.
 */
public final class Settings {

    public static final String DEFAULT_BASE_URL = Provider.OLLAMA_CLOUD.defaultBaseUrl;
    public static final String DEFAULT_MODEL = Provider.OLLAMA_CLOUD.defaultModel;
    /** Keyring entry of the Ollama Cloud key (0.1/0.2 name, kept so the saved key still works). */
    static final String KEYRING_ID = "net.microrepair.jrnetbeansaibrain.apiKey";

    public static final String KEY_FILE = "file";
    public static final String KEY_KEYRING = "keyring";
    public static final String KEY_ENV = "env";
    public static final String KEY_NONE = "none";

    private Settings() {
    }

    public static Preferences prefs() {
        return NbPreferences.forModule(Settings.class);
    }

    // ---------------------------------------------------------------- 0.10.0: the AI on/off switch

    /** Shown when an AI feature is used while the AI features are off. */
    public static final String AI_OFF = "The AI features are off. Turn them on in Tools > Options > Advanced > AI Brain "
            + "(\"Turn on the AI features\").";

    /**
     * The AI features (chat with an AI, Chat/Plan/Agent/Laravel task modes, the offline model, Alt+\\ completion,
     * editor AI actions). Off on a new installation; an installation that already has settings keeps them on.
     * The Laravel tools without AI (experts, generators, docs, editor names, tests) work either way.
     */
    public static synchronized boolean aiEnabled() {
        Preferences p = prefs();
        String v = p.get("aiEnabled", null);
        if (v == null) {
            boolean on;
            try {
                on = aiOnByDefault(p.keys());
            } catch (java.util.prefs.BackingStoreException ex) {
                on = false;
            }
            p.putBoolean("aiEnabled", on);
            return on;
        }
        return Boolean.parseBoolean(v);
    }

    /** The first value of {@link #aiEnabled}: on only when the plugin already saved settings (an update). */
    static boolean aiOnByDefault(String[] savedKeys) {
        for (String k : savedKeys) {
            if (!k.equals("aiEnabled")) {
                return true;
            }
        }
        return false;
    }

    public static synchronized void setAiEnabled(boolean on) {
        prefs().putBoolean("aiEnabled", on);
    }

    /** Throws {@link #AI_OFF} when the AI features are off (every client of a model is made after this check). */
    public static void requireAi() throws IOException {
        if (!aiEnabled()) {
            throw new IOException(AI_OFF);
        }
    }

    // ---------------------------------------------------------------- providers

    /** The provider the chat uses. */
    public static Provider provider() {
        return Provider.byId(prefs().get("provider", ""), Provider.OLLAMA_CLOUD);
    }

    public static void setProvider(Provider p) {
        prefs().put("provider", p.id());
    }

    private static String key(Provider p, String name) {
        return "p." + p.id() + "." + name;
    }

    /** Ollama Cloud falls back to the 0.1/0.2 settings (baseUrl, model, keySource, keyFile). */
    private static String get(Provider p, String name, String def) {
        String v = prefs().get(key(p, name), null);
        if (v == null && p == Provider.OLLAMA_CLOUD) {
            v = prefs().get(name, null);
        }
        return v == null ? def : v;
    }

    public static void put(Provider p, String name, String value) {
        prefs().put(key(p, name), value == null ? "" : value.trim());
    }

    public static String baseUrl(Provider p) {
        String v = get(p, "baseUrl", p.defaultBaseUrl).trim();
        return v.isEmpty() ? p.defaultBaseUrl : v;
    }

    public static String model(Provider p) {
        String v = get(p, "model", p.defaultModel).trim();
        return v.isEmpty() ? p.defaultModel : v;
    }

    /** file | keyring | env | none. */
    public static String keySource(Provider p) {
        return get(p, "keySource", p.needsKey ? KEY_KEYRING : KEY_NONE);
    }

    /** JSON file with an "apiKey" (or "api_key", "key") field, or a text file with only the key. */
    public static String keyFile(Provider p) {
        return get(p, "keyFile", "");
    }

    /** Model of the active provider. */
    public static String model() {
        return model(provider());
    }

    /** "Ollama Cloud · glm-5.3-flash" */
    public static String describe(Provider p) {
        return p.label + (p.api == Provider.Api.COPILOT ? "" : " · " + model(p));
    }

    // ---------------------------------------------------------------- general

    public static boolean think() {
        return prefs().getBoolean("think", true);
    }

    public static double temperature() {
        return prefs().getDouble("temperature", 0.3);
    }

    public static int maxSteps() {
        return Math.max(3, Math.min(200, prefs().getInt("maxSteps", 40)));
    }

    public static int idleTimeoutSeconds() {
        return Math.max(30, prefs().getInt("idleTimeoutSeconds", 180));
    }

    public static int maxOutputTokens() {
        return Math.max(1024, Math.min(128_000, prefs().getInt("maxOutputTokens", 16000)));
    }

    public static boolean showThinking() {
        return prefs().getBoolean("showThinking", true);
    }

    // ---------------------------------------------------------------- privacy, undo, chats, facts

    public static final String PRIVACY_CLOUD = "cloud";
    public static final String PRIVACY_ALWAYS = "always";
    public static final String PRIVACY_OFF = "off";

    /** cloud (every provider except a local one) | always | off. */
    public static String privacyFilter() {
        String v = prefs().get("privacyFilter", PRIVACY_CLOUD);
        return PRIVACY_ALWAYS.equals(v) || PRIVACY_OFF.equals(v) ? v : PRIVACY_CLOUD;
    }

    /** The developer's private words (names of patients, clients, companies...), one per line. */
    public static String privateWordsText() {
        return prefs().get("privateWords", "");
    }

    /** Private words from the settings plus the project's .jrbrain/private-words.txt (and .jrpilot/). */
    public static java.util.List<String> privateWords(Path root) {
        java.util.List<String> out = new java.util.ArrayList<>();
        addWords(out, privateWordsText());
        if (root != null) {
            for (String f : new String[] {".jrbrain/private-words.txt", ".jrpilot/private-words.txt"}) {
                Path p = root.resolve(f);
                if (Files.isRegularFile(p)) {
                    try {
                        addWords(out, Files.readString(p, StandardCharsets.UTF_8));
                    } catch (IOException | RuntimeException ex) {
                        // unreadable list: settings words only
                    }
                }
            }
        }
        return out;
    }

    private static void addWords(java.util.List<String> out, String text) {
        for (String w : text.split("\\r?\\n|,")) {
            String t = w.strip();
            if (t.length() >= 3 && !t.startsWith("#") && !out.contains(t)) {
                out.add(t);
            }
        }
    }

    /** True when what is sent to this provider goes through the privacy filter. */
    public static boolean privacyOn(Provider p) {
        switch (privacyFilter()) {
            case PRIVACY_OFF:
                return false;
            case PRIVACY_ALWAYS:
                return true;
            default:
                return !isLocal(p);
        }
    }

    /**
     * The same for a client in use: decided by where the client really sends (its address and model), so a cloud
     * model of a local Ollama is filtered. May ask the local server; not for the UI thread.
     */
    public static boolean privacyOn(Provider p, ChatClient c) {
        switch (privacyFilter()) {
            case PRIVACY_OFF:
                return false;
            case PRIVACY_ALWAYS:
                return true;
            default:
                return !(p.runsLocally() || p == Provider.OPENAI_COMPATIBLE)
                        || !ChatClient.isLocalAddress(c.endpoint()) || c.sendsToCloud();
        }
    }

    /**
     * A provider whose model runs on this PC or the local network (local Ollama, a local OpenAI-compatible
     * server). A cloud model served through a local Ollama is not local.
     */
    public static boolean isLocal(Provider p) {
        return (p.runsLocally() || p == Provider.OPENAI_COMPATIBLE)
                && ChatClient.isLocalAddress(baseUrl(p)) && !ChatClient.isCloudModelName(model(p));
    }

    // ---------------------------------------------------------------- offline model

    public static final String OFFLINE_OFF = "off";
    public static final String OFFLINE_ASK = "ask";
    public static final String OFFLINE_AUTO = "auto";

    /** off | ask | auto: what to do when the AI provider cannot be reached. */
    public static String offlineMode() {
        String v = prefs().get("offlineMode", OFFLINE_ASK);
        return v.equals(OFFLINE_OFF) || v.equals(OFFLINE_AUTO) ? v : OFFLINE_ASK;
    }

    public static boolean offlineEnabled() {
        return aiEnabled() && !offlineMode().equals(OFFLINE_OFF);
    }

    public static final String ENGINE_OLLAMA = "ollama";
    public static final String ENGINE_BUILTIN = "builtin";
    /** The offline model is the laptop's, through the jrbtbrain laptop bridge (Bluetooth). */
    public static final String ENGINE_LAPTOP = "laptop";

    public static boolean offlineLaptop() {
        return ENGINE_LAPTOP.equals(prefs().get("offlineEngine", ENGINE_OLLAMA));
    }

    /** True = the offline model runs in the plugin's own runner; false = in Ollama. */
    public static boolean offlineBuiltin() {
        return ENGINE_BUILTIN.equals(prefs().get("offlineEngine", ENGINE_OLLAMA));
    }

    public static net.microrepair.jrnetbeansaibrain.core.LocalRunner.Model builtinModel() {
        return net.microrepair.jrnetbeansaibrain.core.LocalRunner.Model.parse(prefs().get("builtinModel", ""));
    }

    private static net.microrepair.jrnetbeansaibrain.core.LocalRunner runner;

    /** The plugin's own folder outside NetBeans (built-in runner, models, downloaded Laravel docs). */
    public static Path localDir() {
        String base = System.getenv("LOCALAPPDATA");
        return base == null || base.isBlank() ? Path.of(System.getProperty("user.home"), ".jrnetbeansaibrain")
                : Path.of(base, "JRNetbeansAIBrain");
    }

    static {
        // the downloaded Laravel documentation is used by every offline answer, not only by its window
        net.microrepair.jrnetbeansaibrain.core.LaravelDocs.setBase(localDir());
    }

    /** The built-in runner; its files are outside the NetBeans folder, so a new NetBeans version keeps them. */
    public static synchronized net.microrepair.jrnetbeansaibrain.core.LocalRunner runner() {
        if (runner == null) {
            runner = new net.microrepair.jrnetbeansaibrain.core.LocalRunner(localDir(), offlineKeepMinutes());
        }
        return runner;
    }

    private static net.microrepair.jrnetbeansaibrain.core.LocalRunner completionRunner;

    /** A second built-in runner for the inline completions (the small model), so the chat's model keeps running. */
    public static synchronized net.microrepair.jrnetbeansaibrain.core.LocalRunner completionRunner() {
        if (completionRunner == null) {
            completionRunner = new net.microrepair.jrnetbeansaibrain.core.LocalRunner(runner().folder(),
                    offlineKeepMinutes()).logTo("runner-completion.log");
        }
        return completionRunner;
    }

    /** Inline completions (Alt+\\ in the editor): on by default. */
    public static boolean aiCompletion() {
        return aiEnabled() && prefs().getBoolean("aiCompletion", true);
    }

    /** The Ollama model of the inline completions. */
    public static String completionOllamaModel() {
        String v = prefs().get("completionModel", "").trim();
        return v.isEmpty() ? "qwen2.5-coder:1.5b" : v;
    }

    /** The name of the offline model, for messages. */
    public static String offlineModel() {
        return offlineBuiltin() ? builtinModel().shortName : offlineLaptop() ? model(Provider.JRBTBRAIN_LAPTOP) + " (laptop)"
                : offlineOllamaModel();
    }

    public static String offlineOllamaModel() {
        String v = prefs().get("offlineModel", "").trim();
        return v.isEmpty() ? Provider.OLLAMA_LOCAL.defaultModel : v;
    }

    public static String offlineUrl() {
        String v = prefs().get("offlineUrl", "").trim();
        return v.isEmpty() ? Provider.OLLAMA_LOCAL.defaultBaseUrl : v;
    }

    /** The client of the offline model: small context, short answers, out of memory after 5 minutes. */
    public static net.microrepair.jrnetbeansaibrain.core.OllamaClient offlineClient() {
        if (offlineLaptop()) {
            // the laptop has a GPU and room: a bigger context than the PC's own offline model
            net.microrepair.jrnetbeansaibrain.core.OllamaClient c = new net.microrepair.jrnetbeansaibrain.core.OllamaClient(
                    baseUrl(Provider.JRBTBRAIN_LAPTOP), "", model(Provider.JRBTBRAIN_LAPTOP), false, 0.2,
                    Math.max(300, idleTimeoutSeconds())).localLimits(16384, 3000, offlineKeepMinutes() + "m");
            c.named("Offline (laptop)");
            return c;
        }
        return offlineClient(offlineUrl(), offlineOllamaModel());
    }

    public static net.microrepair.jrnetbeansaibrain.core.OllamaClient offlineClient(String url, String model) {
        net.microrepair.jrnetbeansaibrain.core.OllamaClient c = new net.microrepair.jrnetbeansaibrain.core.OllamaClient(
                url, "", model, false, 0.2, Math.max(300, idleTimeoutSeconds())).localLimits(8192, 2000,
                offlineKeepMinutes() + "m");
        c.named("Offline");
        return c;
    }

    /** Context of a local Ollama model used as the normal provider (chat, plan and agent). */
    public static int localContextTokens() {
        return Math.max(4096, Math.min(262_144, prefs().getInt("localContextTokens", 16384)));
    }

    /** Save a git stash checkpoint before the first change of a message. */
    public static boolean gitCheckpoint() {
        return prefs().getBoolean("gitCheckpoint", true);
    }

    public static boolean saveChats() {
        return prefs().getBoolean("saveChats", true);
    }

    /** Table columns from the migrations and .env names in the prompt (Laravel). */
    public static boolean laravelFacts() {
        return prefs().getBoolean("laravelFacts", true);
    }

    /** Also php artisan route:list (off by default: it starts the application). */
    public static boolean laravelRoutes() {
        return prefs().getBoolean("laravelRoutes", false);
    }

    // ---------------------------------------------------------------- 0.8.0

    /** Laravel names in the editor: completion of route/view/config/... names and Ctrl+click on them. */
    public static boolean laravelEditor() {
        return prefs().getBoolean("laravelEditor", true);
    }

    /**
     * Minutes the offline model stays in memory after an answer (Ollama keep_alive, the built-in runner's idle
     * stop): the next question then starts at once and reuses what the model already read.
     */
    public static int offlineKeepMinutes() {
        return Math.max(1, Math.min(240, prefs().getInt("offlineKeepMinutes", 15)));
    }

    /** The PHP command used to read the database structure ("php" = the one on the PATH). */
    public static String phpCommand() {
        String v = prefs().get("phpCommand", "").trim();
        return v.isEmpty() ? "php" : v;
    }

    /** The plugin's folder in the NetBeans user folder (saved chats). */
    public static Path dataDir() {
        String user = System.getProperty("netbeans.user");
        return user == null || user.isBlank() ? Path.of(System.getProperty("user.home"), ".jrnetbeansaibrain")
                : Path.of(user, "var", "jrnetbeansaibrain");
    }

    public static Provider.Options options() {
        Provider.Options o = new Provider.Options();
        o.think = think();
        o.temperature = temperature();
        o.idleTimeoutSeconds = idleTimeoutSeconds();
        o.maxTokens = maxOutputTokens();
        o.localContextTokens = localContextTokens();
        return o;
    }

    // ---------------------------------------------------------------- keys

    static String keyringId(Provider p) {
        return p == Provider.OLLAMA_CLOUD ? KEYRING_ID : KEYRING_ID + "." + p.id();
    }

    /** The API key of a provider from its saved source, or "" (never logged or shown). */
    public static String apiKey(Provider p) throws IOException {
        return apiKey(p, keySource(p), null, keyFile(p));
    }

    /**
     * The key from the given source.
     *
     * @param typed a key typed in the form and not saved yet (keyring source), or null
     */
    public static String apiKey(Provider p, String source, char[] typed, String file) throws IOException {
        switch (source) {
            case KEY_NONE:
                return "";
            case KEY_ENV: {
                if (p.envVar.isEmpty()) {
                    throw new IOException(p.label + " has no standard environment variable; choose another key source.");
                }
                String v = System.getenv(p.envVar);
                if (v == null || v.isBlank()) {
                    throw new IOException("The environment variable " + p.envVar + " is not set. Set it and restart "
                            + "NetBeans, or choose another key source in Tools > AI Brain > AI Providers.");
                }
                return v.trim();
            }
            case KEY_FILE:
                return keyFromFile(file);
            default: {
                if (typed != null && typed.length > 0) {
                    return new String(typed).trim();
                }
                char[] k = Keyring.read(keyringId(p));
                if (k == null || k.length == 0) {
                    throw new IOException("No " + p.label + " API key is saved yet. Open Tools > AI Brain > AI Providers "
                            + "and paste it (or point it at your credentials file).");
                }
                return new String(k).trim();
            }
        }
    }

    public static void saveKeyToKeyring(Provider p, char[] key) {
        if (key == null || key.length == 0) {
            Keyring.delete(keyringId(p));
        } else {
            Keyring.save(keyringId(p), key, "JR NetBeans AI Brain - " + p.label + " API key");
        }
    }

    public static boolean keyringHasKey(Provider p) {
        char[] k = Keyring.read(keyringId(p));
        return k != null && k.length > 0;
    }

    /** Read the key from a credentials file (JSON with apiKey/api_key/key, or a one-line text file). */
    public static String keyFromFile(String file) throws IOException {
        if (file == null || file.isBlank()) {
            throw new IOException("No credentials file is set. Choose one in Tools > AI Brain > AI Providers.");
        }
        Path p = Path.of(file.trim());
        if (!Files.isRegularFile(p)) {
            throw new IOException("The credentials file does not exist: " + p);
        }
        String text = Files.readString(p, StandardCharsets.UTF_8).trim();
        if (text.startsWith("﻿")) {
            text = text.substring(1);
        }
        Map<String, Object> m = Json.parseObjectOrNull(text);
        if (m != null) {
            for (String k : new String[] {"apiKey", "api_key", "key", "OLLAMA_API_KEY", "ANTHROPIC_API_KEY",
                "OPENAI_API_KEY", "GEMINI_API_KEY", "token"}) {
                String v = Json.str(m, k, "").trim();
                if (!v.isEmpty()) {
                    return v;
                }
            }
            throw new IOException("The credentials file has no apiKey field: " + p);
        }
        if (!text.isEmpty() && !text.contains("\n") && !text.contains(" ")) {
            return text;
        }
        throw new IOException("The credentials file is not JSON with an apiKey field: " + p);
    }

    // ---------------------------------------------------------------- clients

    /** A client for the active provider. */
    /** The model for Laravel tasks (guided agent); "" in the settings = the chat's model (glm-5.3-flash by default). */
    public static String taskModel(Provider p) {
        String v = prefs().get("taskModel", "").trim();
        if (!v.isEmpty()) {
            return v;
        }
        return model(p);
    }

    /** The second model for Laravel tasks when the first fails; "" in the settings = {@link #strongModel}. */
    public static String taskFallbackModel(Provider p) {
        String v = prefs().get("taskFallback", "").trim();
        if (v.equals("-")) {
            return "";
        }
        return !v.isEmpty() ? v : strongModel(p);
    }

    /** The fallback client for Laravel tasks, or null (none, or the same model as {@link #taskModel}). */
    public static ChatClient taskFallbackClient() throws IOException {
        requireAi();
        Provider p = provider();
        String m = taskFallbackModel(p);
        return m.isEmpty() || m.equalsIgnoreCase(taskModel(p)) ? null : p.client(baseUrl(p), apiKey(p), m, options());
    }

    /** The client for Laravel tasks: the chat's provider with {@link #taskModel}. */
    public static ChatClient taskClient() throws IOException {
        requireAi();
        Provider p = provider();
        return p.client(baseUrl(p), apiKey(p), taskModel(p), options());
    }

    // ---------------------------------------------------------------- 0.9.0: online speed and accuracy

    /** Give the AI the models, columns, routes and files of the request before its first step: on by default. */
    public static boolean autoContext() {
        return prefs().getBoolean("autoContext", true);
    }

    /** Most characters of file text the IDE adds to one request (about a quarter as many tokens). */
    public static int autoContextChars() {
        return Math.max(4_000, Math.min(120_000, prefs().getInt("autoContextChars", 30_000)));
    }

    /** After the AI changes files in Agent mode: check syntax, names and the affected tests, and let it fix. */
    public static boolean autoCheck() {
        return prefs().getBoolean("autoCheck", true);
    }

    /** How many times the AI may fix what the automatic check found (0 = only report it). */
    public static int checkRounds() {
        return Math.max(0, Math.min(5, prefs().getInt("checkRounds", 2)));
    }

    /** Laravel requests that a template covers (CRUD, field, relationship, policy, ...) are made without AI. */
    public static boolean templatesFirst() {
        return prefs().getBoolean("templatesFirst", true);
    }

    /**
     * The model that takes over only after a failure (a fix round that did not pass the check, a failed Laravel task
     * step); everything else uses the chat's model. "" in the settings = kimi-k2.7-code on Ollama Cloud and through
     * jrbtbrain, none for others; "-" = never switch.
     */
    public static String strongModel(Provider p) {
        String v = prefs().get("strongModel", "").trim();
        if (v.equals("-")) {
            return "";
        }
        if (!v.isEmpty()) {
            return v;
        }
        return p == Provider.OLLAMA_CLOUD || p == Provider.JRBTBRAIN ? "kimi-k2.7-code" : "";
    }

    /** The strong model's client, or null (none, or it is already the chat's model). */
    public static ChatClient strongClient(Provider p) throws IOException {
        requireAi();
        String m = strongModel(p);
        return m.isEmpty() || m.equalsIgnoreCase(model(p)) ? null : p.client(baseUrl(p), apiKey(p), m, options());
    }

    public static ChatClient client() throws IOException {
        return client(provider());
    }

    public static ChatClient client(Provider p) throws IOException {
        requireAi();
        return p.client(baseUrl(p), apiKey(p), model(p), options());
    }
}
