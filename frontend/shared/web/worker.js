/**
 * Copyright 2026 The Android Open Source Project
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *      http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 *
 * Modified for What's There: stores the database with the "opfs-sahpool" VFS, which needs no
 * cross-origin isolation headers. Taken from androidx/sqlite/sqlite-web-worker-test/web-worker.
 */

import sqlite3InitModule from '@sqlite.org/sqlite-wasm';

let sqlite3 = null;
let pool = null; // null: OPFS unavailable (old browser, private window, or another tab holds it)

const databases = new Map(); // databaseId -> DB
const statements = new Map(); // statementId -> Stmt

let nextDatabaseId = 0;
let nextStatementId = 0;

function openRequest(id, requestData) {
    try {
        const newDatabaseId = nextDatabaseId++;
        // shortcut: without OPFS the data lives in memory until the tab closes; unsynced changes in that
        // tab are lost then. Happens when a second tab is open; a shared worker would fix that.
        const newDatabase = pool
            ? new pool.OpfsSAHPoolDb('/' + requestData.fileName)
            : new sqlite3.oo1.DB(':memory:', 'c');
        databases.set(newDatabaseId, newDatabase);
        postMessage({'id': id, data: {'databaseId': newDatabaseId}});
    } catch (error) {
        postMessage({'id': id, error: error.message});
    }
}

function prepareRequest(id, requestData) {
    try {
        const newStatementId = nextStatementId++;
        const resultData = {
            'statementId': newStatementId,
            'parameterCount': 0,
            'columnNames': []
        };
        const database = databases.get(requestData.databaseId);
        if (!database) {
            postMessage({'id': id, error: "Invalid database ID: " + requestData.databaseId});
            return;
        }
        const statement = database.prepare(requestData.sql);
        statements.set(newStatementId, statement);
        resultData.parameterCount = sqlite3.capi.sqlite3_bind_parameter_count(statement);
        for (let i = 0; i < statement.columnCount; i++) {
            resultData.columnNames.push(sqlite3.capi.sqlite3_column_name(statement, i));
        }
        postMessage({'id': id, data: resultData});
    } catch (error) {
        postMessage({'id': id, error: error.message});
    }
}

function stepRequest(id, requestData) {
    const statement = statements.get(requestData.statementId);
    if (!statement) {
        postMessage({'id': id, error: "Invalid statement ID: " + requestData.statementId});
        return;
    }
    try {
        const resultData = {
            'rows': [],
            'columnTypes': []
        };
        statement.reset();
        statement.clearBindings();
        for (let i = 0; i < requestData.bindings.length; i++) {
            statement.bind(i + 1, requestData.bindings[i]);
        }
        while (statement.step()) {
            if (!resultData.columnTypes.length) {
                for (let i = 0; i < statement.columnCount; i++) {
                    resultData.columnTypes.push(sqlite3.capi.sqlite3_column_type(statement, i));
                }
            }
            resultData.rows.push(statement.get([]));
        }
        postMessage({'id': id, data: resultData});
    } catch (error) {
        postMessage({'id': id, error: error.message});
    }
}

function closeRequest(id, requestData) {
    if (requestData.statementId !== undefined && requestData.statementId != null) {
        const statement = statements.get(requestData.statementId);
        if (!statement) {
            postMessage({'id': id, error: "Invalid statement ID: " + requestData.statementId});
            return;
        }
        try {
            statement.finalize();
            statements.delete(requestData.statementId);
        } catch (error) {
            postMessage({'id': id, error: error.message});
        }
    }

    if (requestData.databaseId !== undefined && requestData.databaseId != null) {
        const database = databases.get(requestData.databaseId);
        if (!database) {
            postMessage({'id': id, error: "Invalid database ID: " + requestData.databaseId});
            return;
        }
        try {
            database.close();
            databases.delete(requestData.databaseId);
        } catch (error) {
            postMessage({'id': id, error: error.message});
        }
    }
}

const commandMap = {
    'open': openRequest,
    'prepare': prepareRequest,
    'step': stepRequest,
    'close': closeRequest,
};

function handleMessage(e) {
    const requestMsg = e.data;
    if (requestMsg.data == null) {
        postMessage({'id': requestMsg.id, 'error': "Invalid request, missing 'data'."});
        return;
    }
    if (requestMsg.data.cmd == null) {
        postMessage({'id': requestMsg.id, 'error': "Invalid request, missing 'cmd'."});
        return;
    }
    const command = requestMsg.data.cmd;
    const requestHandler = commandMap[command];
    if (requestHandler) {
        requestHandler(requestMsg.id, requestMsg.data);
    } else {
        postMessage({'id': requestMsg.id, 'error': "Invalid request, unknown command: '" + command + "'."});
    }
}

const messageQueue = [];
let ready = false;
onmessage = (e) => {
    if (!ready) {
        messageQueue.push(e);
    } else {
        handleMessage(e);
    }
};

// Room's upsert tries an insert first; SQLite reporting that failed insert is expected, not an error.
sqlite3InitModule({
    printErr: (message) => { if (!String(message).includes('SQLITE_CONSTRAINT')) console.error(message); },
})
    .then(async instance => {
        sqlite3 = instance;
        // On a reload the old page may still hold the database files for a moment: keep trying for a
        // few seconds before falling back to memory (which loses unsynced changes on the next reload).
        for (let attempt = 0; attempt < 15 && !pool; attempt++) {
            try {
                pool = await sqlite3.installOpfsSAHPoolVfs({name: 'whatsthere'});
            } catch (error) {
                if (error?.message?.includes('Missing required OPFS APIs')) break; // HTTP or old browser
                await new Promise((resolve) => setTimeout(resolve, 300));
            }
        }
        if (!pool) console.warn('SQLite: OPFS not available, data is kept in memory only');
    })
    .then(() => {
        ready = true;
        while (messageQueue.length > 0) {
            handleMessage(messageQueue.shift());
        }
    });
