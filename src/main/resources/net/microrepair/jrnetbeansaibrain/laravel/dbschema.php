<?php
// JR NetBeans AI Brain (JRNetbeansAIBrain) - Copyright 2026 Jose Rodriguez Arroyo
// Developer: Jose Rodriguez Arroyo - https://microrepair.net
// Project: https://github.com/jorodriguezpr/JRNetbeansAIBrain
// Licensed under the Apache License, Version 2.0 (http://www.apache.org/licenses/LICENSE-2.0)
// SPDX-License-Identifier: Apache-2.0
//
// Reads the STRUCTURE of a Laravel project's database (tables, columns, keys) with the project's own
// connection settings, and prints it as JSON after the line "@@JRSCHEMA@@". It reads no rows and prints no
// settings or passwords. Usage: php dbschema.php <laravel-root> [connection]

error_reporting(E_ALL & ~E_DEPRECATED & ~E_USER_DEPRECATED & ~E_NOTICE & ~E_WARNING);
ini_set('display_errors', 'stderr');

function jr_out(array $data): void
{
    fwrite(STDOUT, "\n@@JRSCHEMA@@\n" . json_encode($data, JSON_UNESCAPED_SLASHES | JSON_UNESCAPED_UNICODE | JSON_PARTIAL_OUTPUT_ON_ERROR) . "\n");
}

$root = $argv[1] ?? getcwd();
$wanted = $argv[2] ?? '';
try {
    chdir($root);
    require $root . '/vendor/autoload.php';
    $app = require $root . '/bootstrap/app.php';
    $app->make(Illuminate\Contracts\Console\Kernel::class)->bootstrap();
    $names = array_keys((array) config('database.connections', []));
    $default = (string) config('database.default', '');
    $name = $wanted !== '' ? $wanted : $default;
    $db = Illuminate\Support\Facades\DB::connection($name);
    $driver = $db->getDriverName();
    $tables = [];
    $t = function (string $schema, string $table) use (&$tables) {
        $k = $schema . '.' . $table;
        if (!isset($tables[$k])) {
            $tables[$k] = ['schema' => $schema, 'name' => $table, 'columns' => [], 'primary' => [], 'unique' => [], 'foreign' => []];
        }
        return $k;
    };
    $rows = fn (string $sql) => array_map(fn ($r) => array_change_key_case((array) $r, CASE_LOWER), $db->select($sql));
    $defaultSchema = '';

    if ($driver === 'sqlite') {
        foreach ($rows("select name from sqlite_master where type = 'table' and name not like 'sqlite_%' order by name") as $r) {
            $k = $t('', $r['name']);
            $q = str_replace("'", "''", $r['name']);
            foreach ($rows("pragma table_info('$q')") as $c) {
                $type = strtolower((string) $c['type']);
                $len = preg_match('/\((\d+)(?:\s*,\s*(\d+))?\)/', $type, $m) ? (int) $m[1] : null;
                $tables[$k]['columns'][] = ['name' => $c['name'], 'type' => $type, 'dataType' => preg_replace('/\(.*$/', '', $type),
                    'nullable' => !$c['notnull'] && !$c['pk'], 'default' => $c['dflt_value'], 'length' => $len,
                    'precision' => $len, 'scale' => isset($m[2]) ? (int) $m[2] : null,
                    'autoIncrement' => $c['pk'] && $type === 'integer'];
                if ($c['pk']) {
                    $tables[$k]['primary'][] = $c['name'];
                }
            }
            foreach ($rows("pragma foreign_key_list('$q')") as $f) {
                $tables[$k]['foreign'][] = ['columns' => [$f['from']], 'schema' => '', 'table' => $f['table'], 'refColumns' => [$f['to'] ?: 'id']];
            }
            foreach ($rows("pragma index_list('$q')") as $i) {
                if ($i['unique'] && ($i['origin'] ?? 'c') !== 'pk') {
                    $iq = str_replace("'", "''", $i['name']);
                    $cols = array_map(fn ($x) => $x['name'], $rows("pragma index_info('$iq')"));
                    $tables[$k]['unique'][] = $cols;
                }
            }
        }
    } elseif ($driver === 'mysql' || $driver === 'mariadb') {
        foreach ($rows("select table_name as t from information_schema.tables where table_schema = database() and table_type = 'BASE TABLE' order by table_name") as $r) {
            $t('', $r['t']);
        }
        foreach ($rows("select table_name as t, column_name as c, data_type as dt, column_type as ct, is_nullable as n, column_default as d, "
            . "character_maximum_length as l, numeric_precision as p, numeric_scale as s, extra as x, column_key as k "
            . "from information_schema.columns where table_schema = database() order by table_name, ordinal_position") as $c) {
            $k = '.' . $c['t'];
            if (!isset($tables[$k])) {
                continue; // a view
            }
            $tables[$k]['columns'][] = ['name' => $c['c'], 'type' => $c['ct'], 'dataType' => strtolower($c['dt']),
                'nullable' => $c['n'] === 'YES', 'default' => $c['d'], 'length' => $c['l'] === null ? null : (int) $c['l'],
                'precision' => $c['p'] === null ? null : (int) $c['p'], 'scale' => $c['s'] === null ? null : (int) $c['s'],
                'autoIncrement' => stripos((string) $c['x'], 'auto_increment') !== false];
            if ($c['k'] === 'PRI') {
                $tables[$k]['primary'][] = $c['c'];
            }
        }
        foreach ($rows("select table_name as t, column_name as c, referenced_table_name as rt, referenced_column_name as rc "
            . "from information_schema.key_column_usage where table_schema = database() and referenced_table_name is not null") as $f) {
            if (isset($tables['.' . $f['t']])) {
                $tables['.' . $f['t']]['foreign'][] = ['columns' => [$f['c']], 'schema' => '', 'table' => $f['rt'], 'refColumns' => [$f['rc']]];
            }
        }
        $idx = [];
        foreach ($rows("select table_name as t, index_name as i, column_name as c, non_unique as nu from information_schema.statistics "
            . "where table_schema = database() order by table_name, index_name, seq_in_index") as $i) {
            if ((int) $i['nu'] === 0 && $i['i'] !== 'PRIMARY') {
                $idx[$i['t']][$i['i']][] = $i['c'];
            }
        }
        foreach ($idx as $tn => $list) {
            foreach ($list as $cols) {
                if (isset($tables['.' . $tn])) {
                    $tables['.' . $tn]['unique'][] = $cols;
                }
            }
        }
    } elseif ($driver === 'pgsql' || $driver === 'sqlsrv') {
        $pg = $driver === 'pgsql';
        $defaultSchema = $pg ? (string) ($rows('select current_schema() as s')[0]['s'] ?? 'public')
            : (string) ($rows('select schema_name() as s')[0]['s'] ?? 'dbo');
        $where = $pg ? "table_schema = current_schema()" : "table_schema not in ('sys', 'INFORMATION_SCHEMA')";
        foreach ($rows("select table_schema as sc, table_name as t from information_schema.tables where $where and table_type = 'BASE TABLE' order by table_schema, table_name") as $r) {
            $t($r['sc'], $r['t']);
        }
        $ident = $pg ? "case when column_default like 'nextval(%' or is_identity = 'YES' then 1 else 0 end"
            : "columnproperty(object_id(quotename(table_schema) + '.' + quotename(table_name)), column_name, 'IsIdentity')";
        foreach ($rows("select table_schema as sc, table_name as t, column_name as c, data_type as dt, is_nullable as n, column_default as d, "
            . "character_maximum_length as l, numeric_precision as p, numeric_scale as s, $ident as ai "
            . "from information_schema.columns where $where order by table_schema, table_name, ordinal_position") as $c) {
            $k = $c['sc'] . '.' . $c['t'];
            if (!isset($tables[$k])) {
                continue;
            }
            $dt = strtolower($c['dt']);
            $len = $c['l'] === null ? null : (int) $c['l'];
            $tables[$k]['columns'][] = ['name' => $c['c'], 'type' => $dt . ($len !== null && $len > 0 ? "($len)" : ($c['p'] !== null && in_array($dt, ['decimal', 'numeric'], true) ? '(' . $c['p'] . ',' . $c['s'] . ')' : '')),
                'dataType' => $dt, 'nullable' => $c['n'] === 'YES', 'default' => $c['d'], 'length' => $len,
                'precision' => $c['p'] === null ? null : (int) $c['p'], 'scale' => $c['s'] === null ? null : (int) $c['s'],
                'autoIncrement' => (int) $c['ai'] === 1];
        }
        $wc = $pg ? "tc.table_schema = current_schema()" : "tc.table_schema not in ('sys', 'INFORMATION_SCHEMA')";
        $cons = [];
        foreach ($rows("select tc.table_schema as sc, tc.table_name as t, tc.constraint_type as ty, tc.constraint_name as cn, kcu.column_name as c, "
            . "kcu.ordinal_position as pos, kcu2.table_schema as rsc, kcu2.table_name as rt, kcu2.column_name as rc "
            . "from information_schema.table_constraints tc "
            . "join information_schema.key_column_usage kcu on tc.constraint_name = kcu.constraint_name and tc.constraint_schema = kcu.constraint_schema "
            . "left join information_schema.referential_constraints rc on rc.constraint_name = tc.constraint_name and rc.constraint_schema = tc.constraint_schema "
            . "left join information_schema.key_column_usage kcu2 on kcu2.constraint_name = rc.unique_constraint_name "
            . "and kcu2.constraint_schema = rc.unique_constraint_schema and kcu2.ordinal_position = kcu.ordinal_position "
            . "where $wc and tc.constraint_type in ('PRIMARY KEY', 'UNIQUE', 'FOREIGN KEY') order by tc.table_name, tc.constraint_name, kcu.ordinal_position") as $r) {
            $k = $r['sc'] . '.' . $r['t'];
            if (!isset($tables[$k])) {
                continue;
            }
            $cons[$k][$r['cn']]['type'] = $r['ty'];
            $cons[$k][$r['cn']]['cols'][] = $r['c'];
            $cons[$k][$r['cn']]['ref'] = [$r['rsc'], $r['rt']];
            $cons[$k][$r['cn']]['refCols'][] = $r['rc'];
        }
        foreach ($cons as $k => $list) {
            foreach ($list as $c) {
                if ($c['type'] === 'PRIMARY KEY') {
                    $tables[$k]['primary'] = $c['cols'];
                } elseif ($c['type'] === 'UNIQUE') {
                    $tables[$k]['unique'][] = $c['cols'];
                } elseif ($c['ref'][1] !== null) {
                    $tables[$k]['foreign'][] = ['columns' => $c['cols'], 'schema' => (string) $c['ref'][0], 'table' => $c['ref'][1], 'refColumns' => $c['refCols']];
                }
            }
        }
        if (!$pg) {
            // SQL Server: unique indexes that are not constraints
            foreach ($rows("select s.name as sc, t.name as t, i.name as i, c.name as c from sys.indexes i "
                . "join sys.tables t on t.object_id = i.object_id join sys.schemas s on s.schema_id = t.schema_id "
                . "join sys.index_columns ic on ic.object_id = i.object_id and ic.index_id = i.index_id "
                . "join sys.columns c on c.object_id = ic.object_id and c.column_id = ic.column_id "
                . "where i.is_unique = 1 and i.is_primary_key = 0 and i.is_unique_constraint = 0 order by t.name, i.name, ic.key_ordinal") as $r) {
                $idx[$r['sc'] . '.' . $r['t']][$r['i']][] = $r['c'];
            }
            foreach ($idx ?? [] as $k => $list) {
                foreach ($list as $cols) {
                    if (isset($tables[$k])) {
                        $tables[$k]['unique'][] = $cols;
                    }
                }
            }
        }
    } else {
        jr_out(['error' => "The database driver '$driver' is not supported (mysql, mariadb, pgsql, sqlsrv and sqlite are).",
            'connections' => $names, 'default' => $default]);
        exit(0);
    }
    jr_out(['driver' => $driver, 'connection' => $name, 'connections' => $names, 'default' => $default,
        'defaultSchema' => $defaultSchema, 'tables' => array_values($tables)]);
} catch (Throwable $e) {
    $msg = preg_replace('/(password|pwd)\s*=\s*[^;\s]+/i', '$1=***', $e->getMessage());
    jr_out(['error' => get_class($e) . ': ' . mb_substr($msg, 0, 600)]);
}
