package team.dovecotmc.metropolis.region.web;

/**
 * The single self contained page the immigration web panel serves.
 *
 * @author AimedOrpheus
 * @project Metropolis
 */
final class MetroWebPage {
    private MetroWebPage() {
    }

    static final String HTML = """
            <!doctype html>
            <html lang="en">
            <head>
            <meta charset="utf-8">
            <meta name="viewport" content="width=device-width, initial-scale=1">
            <title>Metropolis Immigration</title>
            <style>
              :root { color-scheme: dark; --bg:#14161a; --panel:#1d2027; --line:#2c313b; --text:#e6e8ec; --dim:#9aa1ad; --accent:#e8b64c; --bad:#e2564d; --good:#4caf7d; }
              * { box-sizing: border-box; }
              body { margin:0; background:var(--bg); color:var(--text); font:14px/1.5 system-ui, -apple-system, "Segoe UI", sans-serif; }
              header { display:flex; align-items:center; gap:12px; padding:14px 20px; border-bottom:1px solid var(--line); background:var(--panel); }
              header h1 { font-size:16px; margin:0; letter-spacing:.04em; }
              header .spacer { flex:1; }
              main { padding:20px; max-width:1200px; margin:0 auto; }
              .card { background:var(--panel); border:1px solid var(--line); border-radius:8px; padding:18px; margin-bottom:16px; }
              label { display:block; font-size:12px; color:var(--dim); margin-bottom:4px; text-transform:uppercase; letter-spacing:.06em; }
              input, select, button { font:inherit; color:inherit; background:#252932; border:1px solid var(--line); border-radius:5px; padding:7px 10px; }
              input:focus, select:focus { outline:2px solid var(--accent); outline-offset:-1px; }
              button { cursor:pointer; }
              button.primary { background:var(--accent); color:#1a1a1a; border-color:var(--accent); font-weight:600; }
              button.danger { border-color:var(--bad); color:var(--bad); }
              .row { display:flex; gap:10px; flex-wrap:wrap; align-items:flex-end; }
              table { width:100%; border-collapse:collapse; }
              th, td { text-align:left; padding:8px 10px; border-bottom:1px solid var(--line); vertical-align:top; }
              th { font-size:12px; color:var(--dim); text-transform:uppercase; letter-spacing:.06em; }
              tr.detail td { background:#191c22; }
              .pill { display:inline-block; padding:1px 8px; border-radius:999px; font-size:12px; border:1px solid var(--line); }
              .pill.online { border-color:var(--good); color:var(--good); }
              .pill.banned { border-color:var(--bad); color:var(--bad); }
              .dim { color:var(--dim); }
              .msg { margin-top:10px; min-height:20px; }
              .msg.error { color:var(--bad); }
              .msg.ok { color:var(--good); }
              .hidden { display:none; }
              ul.records { margin:6px 0 0; padding-left:18px; }
              ul.records li { margin-bottom:2px; }
              a.button-link { display:inline-block; text-decoration:none; background:#252932; border:1px solid var(--line); border-radius:5px; padding:7px 10px; color:inherit; }
              a.button-link:hover { border-color:var(--accent); }
              .cloud { margin-top:10px; }
              .cloud table { margin-top:4px; }
              .cloud .tab-name { color:var(--accent); font-weight:600; margin-top:8px; }
            </style>
            </head>
            <body>

            <section id="login-view">
              <main>
                <div class="card" style="max-width:380px;margin:60px auto;">
                  <h1 style="margin-top:0;font-size:18px;">Metropolis Immigration</h1>
                  <p class="dim" style="margin-top:0;">City manager sign in.</p>
                  <div style="margin-bottom:10px;">
                    <label for="username">User name</label>
                    <input id="username" autocomplete="username" style="width:100%;">
                  </div>
                  <div style="margin-bottom:14px;">
                    <label for="pin">PIN</label>
                    <input id="pin" type="password" autocomplete="current-password" style="width:100%;">
                  </div>
                  <button class="primary" id="login-button" style="width:100%;">Sign in</button>
                  <div class="msg" id="login-msg"></div>
                </div>
              </main>
            </section>

            <section id="panel-view" class="hidden">
              <header>
                <h1>Metropolis Immigration</h1>
                <span class="spacer"></span>
                <input id="filter" placeholder="Filter by name, ID or region">
                <button id="refresh">Refresh</button>
                <button id="logout">Sign out</button>
              </header>
              <main>
                <div class="card">
                  <table>
                    <thead>
                      <tr><th>Player</th><th>ID number</th><th>Rank</th><th>Belongs to</th><th>Currently in</th><th>Bans</th><th></th></tr>
                    </thead>
                    <tbody id="rows"></tbody>
                  </table>
                </div>

                <div class="card">
                  <h2 style="margin:0 0 4px;font-size:15px;">Ranks and command rules</h2>
                  <p class="dim" style="margin:0 0 12px;">
                    A blacklist refuses only the listed commands. A whitelist refuses everything else.
                    The console is never gated, so it can always undo a rule that locks people out.
                  </p>
                  <table>
                    <thead>
                      <tr><th>Rank</th><th>Level</th><th>Mode</th><th>Commands</th><th></th></tr>
                    </thead>
                    <tbody id="rank-rows"></tbody>
                  </table>
                  <div class="row" style="margin-top:14px;">
                    <div><label for="new-rank">New rank id</label><input id="new-rank" size="14"></div>
                    <div><label for="new-level">Level</label><input id="new-level" type="number" min="0" max="100" value="10" size="5"></div>
                    <button id="create-rank">Create rank</button>
                  </div>
                </div>

                <div class="msg" id="panel-msg"></div>
              </main>
            </section>

            <script>
            const state = { players: [], regions: [], ranks: [], defaultRank: "", open: null };

            function el(id) { return document.getElementById(id); }

            function say(target, text, kind) {
              const node = el(target);
              node.textContent = text || "";
              node.className = "msg" + (kind ? " " + kind : "");
            }

            function esc(value) {
              const node = document.createElement("span");
              node.textContent = value === null || value === undefined ? "" : String(value);
              return node.innerHTML;
            }

            function when(millis) {
              if (!millis) { return "-"; }
              return new Date(Number(millis)).toLocaleString();
            }

            function banPeriod(ban) {
              return ban.expiry ? when(ban.start) + " to " + when(ban.expiry) : "permanent";
            }

            async function api(path, body) {
              const options = { method: body ? "POST" : "GET", headers: { "Content-Type": "application/json" } };
              if (body) { options.body = JSON.stringify(body); }
              const response = await fetch(path, options);
              if (response.status === 401) { showLogin(); throw new Error("unauthorised"); }
              return response.json();
            }

            function showLogin() {
              el("login-view").classList.remove("hidden");
              el("panel-view").classList.add("hidden");
            }

            function showPanel() {
              el("login-view").classList.add("hidden");
              el("panel-view").classList.remove("hidden");
            }

            async function load() {
              const data = await api("/api/data");
              if (data.error) { say("panel-msg", "Could not load data: " + data.error, "error"); return; }
              state.players = data.players || [];
              state.regions = data.regions || [];
              state.ranks = data.ranks || [];
              state.defaultRank = data.defaultRank || "";
              render();
            }

            function matches(player, needle) {
              if (!needle) { return true; }
              const hay = [player.name, player.idNumber, player.startRegion, player.region, player.rank].join(" ").toLowerCase();
              return hay.indexOf(needle) >= 0;
            }

            function options(names, selected) {
              const list = names.slice();
              if (selected && list.indexOf(selected) < 0) { list.push(selected); }
              return list.map(function (name) {
                return "<option value=\\"" + esc(name) + "\\"" + (name === selected ? " selected" : "") + ">" + esc(name) + "</option>";
              }).join("");
            }

            function regionOptions(selected) {
              return options(state.regions, selected);
            }

            function rankOptions(selected) {
              return options(state.ranks.map(function (rank) { return rank.id; }), selected);
            }

            function render() {
              const needle = el("filter").value.trim().toLowerCase();
              const rows = [];

              state.players.filter(function (player) { return matches(player, needle); }).forEach(function (player) {
                const banPills = (player.bans || []).map(function (ban) {
                  return "<span class=\\"pill banned\\">" + esc(ban.region) + "</span>";
                }).join(" ");

                rows.push(
                  "<tr>" +
                  "<td>" + esc(player.name) + " " + (player.online ? "<span class=\\"pill online\\">online</span>" : "") + "</td>" +
                  "<td>" + esc(player.idNumber) + " <span class=\\"dim\\">gen " + esc(player.idGeneration) + "</span></td>" +
                  "<td><span class=\\"pill\\">" + esc(player.rank || "-") + "</span> <span class=\\"dim\\">" + esc(player.rankLevel) + "</span></td>" +
                  "<td>" + esc(player.startRegion || "-") + "</td>" +
                  "<td>" + esc(player.region || "-") + "</td>" +
                  "<td>" + (banPills || "<span class=\\"dim\\">none</span>") + "</td>" +
                  "<td><button data-open=\\"" + esc(player.uuid) + "\\">" + (state.open === player.uuid ? "Close" : "Manage") + "</button></td>" +
                  "</tr>");

                if (state.open === player.uuid) {
                  rows.push("<tr class=\\"detail\\"><td colspan=\\"7\\">" + detail(player) + "</td></tr>");
                }
              });

              el("rows").innerHTML = rows.join("") ||
                "<tr><td colspan=\\"7\\" class=\\"dim\\">No players on record yet.</td></tr>";

              renderRanks();

              Array.prototype.forEach.call(document.querySelectorAll("[data-open]"), function (button) {
                button.addEventListener("click", function () {
                  state.open = state.open === button.dataset.open ? null : button.dataset.open;
                  render();
                });
              });

              Array.prototype.forEach.call(document.querySelectorAll("[data-action]"), function (button) {
                button.addEventListener("click", function () { act(button); });
              });

              Array.prototype.forEach.call(document.querySelectorAll("[data-rank-action]"), function (button) {
                button.addEventListener("click", function () { rankAct(button); });
              });

              Array.prototype.forEach.call(document.querySelectorAll("[data-cloud]"), function (button) {
                button.addEventListener("click", function () { loadCloud(button.dataset.cloud); });
              });
            }

            function renderRanks() {
              const rows = state.ranks.map(function (rank) {
                const id = esc(rank.id);
                const isDefault = rank.id === state.defaultRank;
                const modeSelect =
                  "<select data-rank-field=\\"mode\\" data-rank=\\"" + id + "\\">" +
                  "<option value=\\"BLACKLIST\\"" + (rank.mode === "BLACKLIST" ? " selected" : "") + ">blacklist</option>" +
                  "<option value=\\"WHITELIST\\"" + (rank.mode === "WHITELIST" ? " selected" : "") + ">whitelist</option>" +
                  "</select> <button data-rank-action=\\"rank_mode\\" data-rank=\\"" + id + "\\">Apply</button>";

                const commands = (rank.commands || []).length
                  ? esc((rank.commands || []).join(", "))
                  : "<span class=\\"dim\\">none</span>";

                return "<tr>" +
                  "<td>" + id + (isDefault ? " <span class=\\"pill\\">default</span>" : "") + "</td>" +
                  "<td>" + esc(rank.level) + "</td>" +
                  "<td>" + modeSelect + "</td>" +
                  "<td>" + commands +
                  "<div class=\\"row\\" style=\\"margin-top:6px;\\">" +
                  "<input data-rank-field=\\"command\\" data-rank=\\"" + id + "\\" placeholder=\\"command\\" size=\\"12\\">" +
                  "<button data-rank-action=\\"rank_add\\" data-rank=\\"" + id + "\\">Add</button>" +
                  "<button data-rank-action=\\"rank_remove\\" data-rank=\\"" + id + "\\">Remove</button>" +
                  "<button data-rank-action=\\"rank_clear\\" data-rank=\\"" + id + "\\">Clear</button>" +
                  "</div></td>" +
                  "<td>" +
                  "<button data-rank-action=\\"set_default_rank\\" data-rank=\\"" + id + "\\">Make default</button> " +
                  "<button class=\\"danger\\" data-rank-action=\\"rank_delete\\" data-rank=\\"" + id + "\\">Delete</button>" +
                  "</td></tr>";
              }).join("");

              el("rank-rows").innerHTML = rows ||
                "<tr><td colspan=\\"5\\" class=\\"dim\\">No ranks defined.</td></tr>";
            }

            function detail(player) {
              const records = (player.records || []).slice().reverse().map(function (record) {
                const detailText = record.reason ? " - " + esc(record.reason) : "";
                const expiry = record.type === "BAN" ? " (" + (record.expiry ? "until " + when(record.expiry) : "permanent") + ")" : "";
                return "<li><b>" + esc(record.type) + "</b> " + esc(record.region || "-") + detailText + expiry +
                  " <span class=\\"dim\\">" + when(record.time) + " by " + esc(record.actor || "?") + "</span></li>";
              }).join("");

              const bans = (player.bans || []).map(function (ban) {
                return "<li>" + esc(ban.region) + " - " + esc(ban.reason || "no reason given") +
                  " <span class=\\"dim\\">" + esc(banPeriod(ban)) + ", by " + esc(ban.bannedBy || "?") + "</span></li>";
              }).join("");

              const uuid = esc(player.uuid);
              return "" +
                "<div class=\\"row\\">" +
                "  <div><label>Region</label><select data-field=\\"region\\" data-for=\\"" + uuid + "\\">" + regionOptions(player.region) + "</select></div>" +
                "  <div><label>Duration</label><input data-field=\\"duration\\" data-for=\\"" + uuid + "\\" value=\\"7d\\" size=\\"8\\"></div>" +
                "  <div><label>Rank</label><select data-field=\\"rank\\" data-for=\\"" + uuid + "\\">" + rankOptions(player.rank) + "</select></div>" +
                "  <div style=\\"flex:1;min-width:200px;\\"><label>Reason</label><input data-field=\\"reason\\" data-for=\\"" + uuid + "\\" style=\\"width:100%;\\"></div>" +
                "</div>" +
                "<div class=\\"row\\" style=\\"margin-top:10px;\\">" +
                "  <button class=\\"danger\\" data-action=\\"ban\\" data-for=\\"" + uuid + "\\">Ban</button>" +
                "  <button data-action=\\"unban\\" data-for=\\"" + uuid + "\\">Unban</button>" +
                "  <button class=\\"danger\\" data-action=\\"kick\\" data-for=\\"" + uuid + "\\">Kick</button>" +
                "  <button data-action=\\"set_rank\\" data-for=\\"" + uuid + "\\">Set rank</button>" +
                "  <button data-action=\\"warn\\" data-for=\\"" + uuid + "\\">Warn</button>" +
                "  <button data-action=\\"note\\" data-for=\\"" + uuid + "\\">Add note</button>" +
                "  <button data-action=\\"set_region\\" data-for=\\"" + uuid + "\\">Set current region</button>" +
                "  <button data-action=\\"set_start_region\\" data-for=\\"" + uuid + "\\">Set start region</button>" +
                "  <button data-action=\\"reissue_id\\" data-for=\\"" + uuid + "\\">Reissue ID</button>" +
                "  <button data-action=\\"add_manager\\" data-for=\\"" + uuid + "\\">Grant manager</button>" +
                "  <button data-action=\\"remove_manager\\" data-for=\\"" + uuid + "\\">Revoke manager</button>" +
                "  <button data-cloud=\\"" + uuid + "\\">Cloud storage</button>" +
                "  <a class=\\"button-link\\" href=\\"/api/cloud/download?uuid=" + uuid + "\\">Download storage</a>" +
                "</div>" +
                "<div id=\\"cloud-" + uuid + "\\" class=\\"cloud\\"></div>" +
                "<p class=\\"dim\\" style=\\"margin-bottom:2px;\\">Manages: " + (esc((player.manages || []).join(", ")) || "nothing") + "</p>" +
                "<p style=\\"margin:10px 0 2px;\\"><b>Active bans</b></p><ul class=\\"records\\">" + (bans || "<li class=\\"dim\\">none</li>") + "</ul>" +
                "<p style=\\"margin:10px 0 2px;\\"><b>Record book</b></p><ul class=\\"records\\">" + (records || "<li class=\\"dim\\">empty</li>") + "</ul>";
            }

            async function loadCloud(uuid) {
              const host = el("cloud-" + uuid);
              if (!host) { return; }
              if (host.innerHTML) { host.innerHTML = ""; return; }

              const data = await api("/api/cloud?uuid=" + encodeURIComponent(uuid));
              if (data.error) { say("panel-msg", "Could not read storage: " + data.error, "error"); return; }

              const tabs = (data.tabs || []).map(function (tab) {
                const rows = (tab.items || []).map(function (item) {
                  return "<tr><td>" + esc(item.slot) + "</td><td>" + esc(item.count) + "</td>" +
                    "<td>" + esc(item.name) + "</td><td class=\"dim\">" + esc(item.id) + "</td>" +
                    "<td>" + (item.hasNbt ? "<span class=\"pill\">NBT</span>" : "") + "</td></tr>";
                }).join("");
                return "<p class=\"tab-name\">" + esc(tab.name) + "</p>" +
                  (rows
                    ? "<table><thead><tr><th>Slot</th><th>Count</th><th>Item</th><th>Id</th><th></th></tr></thead><tbody>" + rows + "</tbody></table>"
                    : "<p class=\"dim\">empty</p>");
              }).join("");

              host.innerHTML =
                "<p class=\"dim\">Auto sort: " + (data.autoSort ? "on" : "off") +
                " &middot; Shared with: " + (esc((data.sharedWith || []).join(", ")) || "nobody") + "</p>" + tabs;
            }

            function fieldValue(uuid, field) {
              const node = document.querySelector("[data-field=" + JSON.stringify(field) + "][data-for=" + JSON.stringify(uuid) + "]");
              return node ? node.value : "";
            }

            function rankFieldValue(rank, field) {
              const node = document.querySelector("[data-rank-field=" + JSON.stringify(field) + "][data-rank=" + JSON.stringify(rank) + "]");
              return node ? node.value : "";
            }

            async function send(payload, label) {
              const result = await api("/api/action", payload);
              if (result.error) {
                say("panel-msg", "Failed: " + result.error, "error");
              } else {
                say("panel-msg", label + " applied.", "ok");
                await load();
              }
            }

            async function act(button) {
              const uuid = button.dataset.for;
              await send({
                action: button.dataset.action,
                uuid: uuid,
                region: fieldValue(uuid, "region"),
                duration: fieldValue(uuid, "duration"),
                reason: fieldValue(uuid, "reason"),
                rank: fieldValue(uuid, "rank")
              }, button.dataset.action);
            }

            async function rankAct(button) {
              const rank = button.dataset.rank;
              await send({
                action: button.dataset.rankAction,
                rank: rank,
                mode: rankFieldValue(rank, "mode"),
                command: rankFieldValue(rank, "command")
              }, button.dataset.rankAction);
            }

            el("login-button").addEventListener("click", async function () {
              const result = await fetch("/api/login", {
                method: "POST",
                headers: { "Content-Type": "application/json" },
                body: JSON.stringify({ username: el("username").value, pin: el("pin").value })
              }).then(function (response) { return response.json(); });

              if (result.ok) {
                el("pin").value = "";
                say("login-msg", "");
                showPanel();
                load();
              } else if (result.error === "locked_out") {
                say("login-msg", "Too many attempts. Try again in a few minutes.", "error");
              } else {
                say("login-msg", "Wrong user name or PIN.", "error");
              }
            });

            el("pin").addEventListener("keydown", function (event) {
              if (event.key === "Enter") { el("login-button").click(); }
            });

            el("create-rank").addEventListener("click", async function () {
              await send({
                action: "rank_create",
                rank: el("new-rank").value.trim().toLowerCase(),
                level: Number(el("new-level").value) || 0
              }, "rank_create");
              el("new-rank").value = "";
            });

            el("refresh").addEventListener("click", function () { load(); });
            el("filter").addEventListener("input", function () { render(); });
            el("logout").addEventListener("click", async function () {
              await fetch("/api/logout", { method: "POST" });
              showLogin();
            });

            api("/api/data").then(function (data) {
              if (data && data.players) {
                state.players = data.players;
                state.regions = data.regions || [];
                state.ranks = data.ranks || [];
                state.defaultRank = data.defaultRank || "";
                showPanel();
                render();
              }
            }).catch(function () { showLogin(); });
            </script>
            </body>
            </html>
            """;
}
