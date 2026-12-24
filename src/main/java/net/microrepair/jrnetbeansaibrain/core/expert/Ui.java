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
package net.microrepair.jrnetbeansaibrain.core.expert;

/** CSS classes of the generated views for the project's CSS framework (Tailwind, Bootstrap 5 or none). */
public final class Ui {
    public final String page;
    public final String header;
    public final String h1;
    public final String primary;
    public final String secondary;
    public final String link;
    public final String danger;
    public final String muted;
    public final String tableWrap;
    public final String table;
    public final String th;
    public final String td;
    public final String actions;
    public final String field;
    public final String label;
    public final String input;
    public final String select;
    public final String textarea;
    public final String invalid;
    public final String error;
    public final String checkRow;
    public final String checkbox;
    public final String alert;
    public final String card;
    public final String dl;
    public final String dt;
    public final String dd;
    public final String buttons;
    public final String pagination;

    private Ui(String css) {
        switch (css) {
            case "tailwind":
                page = "space-y-6";
                header = "flex items-center justify-between gap-4";
                h1 = "text-2xl font-semibold text-gray-900";
                primary = "inline-flex items-center rounded-md bg-indigo-600 px-4 py-2 text-sm font-medium text-white "
                        + "hover:bg-indigo-500";
                secondary = "inline-flex items-center rounded-md border border-gray-300 bg-white px-4 py-2 text-sm "
                        + "font-medium text-gray-700 hover:bg-gray-50";
                link = "text-sm font-medium text-indigo-600 hover:text-indigo-500";
                danger = "text-sm font-medium text-red-600 hover:text-red-500";
                muted = "text-sm text-gray-500";
                tableWrap = "overflow-x-auto rounded-lg border border-gray-200 bg-white shadow-sm";
                table = "min-w-full divide-y divide-gray-200 text-sm";
                th = "px-4 py-3 text-left font-medium text-gray-600";
                td = "px-4 py-3 text-gray-800";
                actions = "px-4 py-3 text-right whitespace-nowrap space-x-3";
                field = "";
                label = "block text-sm font-medium text-gray-700";
                input = "mt-1 block w-full rounded-md border border-gray-300 px-3 py-2 shadow-sm focus:border-indigo-500 "
                        + "focus:outline-none focus:ring-1 focus:ring-indigo-500";
                select = input;
                textarea = input;
                invalid = "border-red-500";
                error = "mt-1 text-sm text-red-600";
                checkRow = "flex items-center gap-2";
                checkbox = "h-4 w-4 rounded border-gray-300 text-indigo-600";
                alert = "rounded-md border border-green-200 bg-green-50 px-4 py-3 text-sm text-green-800";
                card = "space-y-5 rounded-lg border border-gray-200 bg-white p-6 shadow-sm";
                dl = "divide-y divide-gray-100";
                dt = "text-sm font-medium text-gray-500";
                dd = "mt-1 text-sm text-gray-900";
                buttons = "flex items-center gap-3";
                pagination = "";
                break;
            case "bootstrap":
                page = "container py-4";
                header = "d-flex align-items-center justify-content-between mb-3";
                h1 = "h3 mb-0";
                primary = "btn btn-primary";
                secondary = "btn btn-outline-secondary";
                link = "btn btn-sm btn-outline-primary";
                danger = "btn btn-sm btn-outline-danger";
                muted = "text-muted";
                tableWrap = "table-responsive";
                table = "table table-striped align-middle";
                th = "";
                td = "";
                actions = "text-end text-nowrap";
                field = "mb-3";
                label = "form-label";
                input = "form-control";
                select = "form-select";
                textarea = "form-control";
                invalid = "is-invalid";
                error = "invalid-feedback";
                checkRow = "form-check";
                checkbox = "form-check-input";
                alert = "alert alert-success";
                card = "card card-body";
                dl = "row";
                dt = "col-sm-3";
                dd = "col-sm-9";
                buttons = "d-flex gap-2";
                pagination = "'pagination::bootstrap-5'";
                break;
            default:
                page = "";
                header = "";
                h1 = "";
                primary = "";
                secondary = "";
                link = "";
                danger = "";
                muted = "";
                tableWrap = "";
                table = "";
                th = "";
                td = "";
                actions = "";
                field = "";
                label = "";
                input = "";
                select = "";
                textarea = "";
                invalid = "";
                error = "";
                checkRow = "";
                checkbox = "";
                alert = "";
                card = "";
                dl = "";
                dt = "";
                dd = "";
                buttons = "";
                pagination = "";
        }
    }

    public static Ui of(String css) {
        return new Ui(css);
    }

    /** {@code class="..."} with a space before it, or "" when there are no classes. */
    public static String cls(String c) {
        return c == null || c.isEmpty() ? "" : " class=\"" + c + "\"";
    }

    /** The class of an input that turns red when its field has an error. */
    public String inputClass(String base, String field) {
        if (base.isEmpty()) {
            return "";
        }
        return " class=\"" + base + (invalid.isEmpty() ? "" : " @error('" + field + "') " + invalid + " @enderror") + "\"";
    }
}
