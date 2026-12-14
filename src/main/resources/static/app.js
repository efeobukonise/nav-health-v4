/* Nav Health: browser code. It sends what the user does to the Java server (/api/...) and shows the answers. */
"use strict";

/* ---------- helpers ---------- */
const $ = s => document.querySelector(s);
const $$ = s => [...document.querySelectorAll(s)];
const esc = s => String(s ?? "").replace(/[&<>"']/g, c => ({ "&":"&amp;","<":"&lt;",">":"&gt;",'"':"&quot;","'":"&#39;" }[c]));
const store = {
  get(k, d){ try{ const v = localStorage.getItem(k); return v == null ? d : JSON.parse(v); }catch(e){ return d; } },
  set(k, v){ try{ localStorage.setItem(k, JSON.stringify(v)); }catch(e){} }
};
function toast(t){ const el = $("#toast"); el.textContent = t; el.classList.add("on"); clearTimeout(toast._t); toast._t = setTimeout(() => el.classList.remove("on"), 2800); }
function spinner(btn){ const label = btn.innerHTML; btn.disabled = true; btn.innerHTML = '<span class="spin"></span>'; return () => { btn.disabled = false; btn.innerHTML = label; }; }
const digits = s => String(s || "").match(/\d{2,6}/g) || [];

/* Where the Java server is. Empty = same website. Set in config.js when the page is hosted separately (e.g. Netlify). */
const API_BASE = String(window.NAV_API_BASE || "").replace(/\/+$/, "");

const NO_SERVER = "Can't reach the Nav Health server. If this page is on Netlify, the Java server must be running (for example on Render) and its address set in config.js.";
async function api(path, opts = {}){
  let res;
  try{
    res = await fetch(API_BASE + path, {
      method: opts.method || "GET",
      headers: { "Content-Type": "application/json" },
      body: opts.body ? JSON.stringify(opts.body) : undefined
    });
  }catch(e){ throw new Error(NO_SERVER); }
  let data = null; try { data = await res.json(); } catch(e) {}
  // A non-JSON reply (e.g. Netlify's "Page not found") means the Java server isn't behind this address.
  if (data === null && !res.ok) throw new Error(NO_SERVER);
  if (!res.ok) throw new Error((data && data.error) || ("Request failed (" + res.status + ")"));
  return data;
}

/* ---------- state ---------- */
let META = { defaultLocation:{ label:"Yaba, Lagos, Nigeria", lat:6.5095, lon:3.3711, countryCode:"NG" }, radiiKm:[2,5,10,20], types:[] };
let loc = store.get("nav.loc", null);             // {label, lat, lon}
let radius = store.get("nav.radius", 5);
const F = { q:"", types:new Set(), er:false, own:"all" };
let lastResults = [];
let area = { place:{ countryCode:"", countryName:"", state:"" }, emergency:null, live:true, notice:"" };

/* ---------- location ---------- */
function setLocation(l){
  loc = { label:l.label, lat:+l.lat, lon:+l.lon }; store.set("nav.loc", loc);
  $("#placeList").classList.remove("on");
  renderLoc(); loadFacilities();
}
function renderLoc(){
  $("#curLoc").innerHTML = `Showing care within <b>${radius} km</b> of <b>${esc(loc.label)}</b>`;
  $("#gmGo").href = "https://www.google.com/maps/search/hospitals/@" + loc.lat + "," + loc.lon + ",14z";
}
$("#placeForm").onsubmit = async e => {
  e.preventDefault();
  const q = $("#placeQ").value.trim(); if (q.length < 2){ toast("Type a town, city or address"); return; }
  const done = spinner($("#placeBtn")); const list = $("#placeList");
  try{
    const places = await api("/api/places?q=" + encodeURIComponent(q));
    if (!places.length){ list.innerHTML = `<button disabled>No places found. Try adding the country name.</button>`; list.classList.add("on"); return; }
    if (places.length === 1){ setLocation(places[0]); return; }
    list.innerHTML = places.map((p, i) => `<button data-i="${i}">${esc(p.label)}</button>`).join("");
    list.classList.add("on");
    list.onclick = ev => { const b = ev.target.closest("[data-i]"); if (b) setLocation(places[+b.dataset.i]); };
  }catch(err){ toast(err.message); }
  finally{ done(); }
};
document.addEventListener("click", e => { if (!e.target.closest("#placeForm") && !e.target.closest("#placeList")) $("#placeList").classList.remove("on"); });
$("#nearMe").onclick = () => {
  if (!navigator.geolocation){ toast("Your browser can't share its location. Search for a place instead."); return; }
  const done = spinner($("#nearMe"));
  navigator.geolocation.getCurrentPosition(
    p => { done(); setLocation({ label:"Your current location", lat:p.coords.latitude.toFixed(5), lon:p.coords.longitude.toFixed(5) }); },
    () => { done(); toast("Location not available. Allow location access, or search for a place."); },
    { enableHighAccuracy:false, timeout:12000, maximumAge:300000 });
};
$("#radius").onchange = e => { radius = +e.target.value; store.set("nav.radius", radius); renderLoc(); loadFacilities(); };

/* ---------- emergency banner ---------- */
function renderSos(){
  const em = area.emergency; const where = area.place.countryName ? " in " + esc(area.place.countryName) : "";
  if (em && em.known){
    const nums = [em.call, ...digits(em.also)].filter((v, i, a) => v && a.indexOf(v) === i);
    $("#sosText").innerHTML = `<b>Medical emergency${where}?</b> Call for an ambulance now.${em.note ? " " + esc(em.note) : ""}`;
    $("#sosNums").innerHTML = "Dial " + nums.map(n => `<a href="tel:${esc(n)}">${esc(n)}</a>`).join("");
  } else {
    $("#sosText").innerHTML = `<b>Medical emergency${where}?</b> ${esc(em ? em.note : "Call your local emergency number.")}`;
    $("#sosNums").innerHTML = "";
  }
}

/* ---------- FIND ---------- */
const TYPE_CHIPS = ["Hospital","Clinic","Doctor","Pharmacy","Dentist","Laboratory","Children's","Maternity","Mental health","Teaching hospital","Specialist","Primary health centre"];
$("#typeChips").innerHTML = TYPE_CHIPS.map(t => `<button class="chip" data-type="${esc(t)}">${esc(t)}</button>`).join("");
$("#typeChips").onclick = e => { const b = e.target.closest("[data-type]"); if(!b) return; const t = b.dataset.type; F.types.has(t) ? F.types.delete(t) : F.types.add(t); b.classList.toggle("on"); loadFacilities(); };
$("#f24").onclick = e => { F.er = !F.er; e.currentTarget.classList.toggle("on", F.er); loadFacilities(); };
$$("[data-own]").forEach(b => b.onclick = () => { F.own = b.dataset.own; $$("[data-own]").forEach(x => x.classList.toggle("on", x === b)); loadFacilities(); });
$("#ownAll").classList.add("on");
let qTimer; $("#q").oninput = e => { F.q = e.target.value.trim(); clearTimeout(qTimer); qTimer = setTimeout(loadFacilities, 250); };

let loadSeq = 0;
async function loadFacilities(){
  const seq = ++loadSeq;
  $("#count").textContent = "Searching for care near " + loc.label + "…";
  if (!lastResults.length) $("#results").innerHTML = `<div class="card empty"><span class="spin"></span> Searching OpenStreetMap and the app's own list…</div>`;
  const p = new URLSearchParams({ lat:loc.lat, lon:loc.lon, radius, q:F.q, ownership:F.own, emergency:String(F.er), types:[...F.types].join(",") });
  try{
    const r = await api("/api/facilities?" + p);
    if (seq !== loadSeq) return;
    area = r; lastResults = r.facilities;
    renderSos(); renderFind();
  }catch(e){ if (seq === loadSeq) $("#results").innerHTML = `<div class="card empty">${esc(e.message)}</div>`; }
}
function directionsUrl(f){ return "https://www.google.com/maps/dir/?api=1&destination=" + f.lat + "," + f.lon; }
function osmUrl(f){ const m = /^osm-(node|way|relation)-(\d+)$/.exec(f.id); return m ? `https://www.openstreetmap.org/${m[1]}/${m[2]}` : ""; }
function sourceBadge(f){
  if (f.source === "osm") return '<span class="badge osm">OpenStreetMap</span>';
  if (f.source === "community") return '<span class="badge comm">Community added</span>';
  return '<span class="badge cur">Checked list</span>';
}

function renderFind(){
  const list = lastResults;
  $("#count").textContent = `${list.length} ${list.length === 1 ? "place" : "places"} within ${radius} km · nearest first`;
  const notice = area.notice ? `<div class="notice">${esc(area.notice)}</div>` : "";
  if(!list.length){
    $("#results").innerHTML = notice + `<div class="card empty">No facilities found here. Try a bigger distance, remove a filter, or add one you know. OpenStreetMap data is thinner in some places.</div>`;
    renderMap([]); return;
  }
  $("#results").innerHTML = notice + list.map(f => {
    const d = f.distanceKm, ou = osmUrl(f);
    const own = f.ownership && f.ownership !== "Not stated" ? `<span class="badge ${f.ownership === "Private" ? "priv" : "pub"}">${esc(f.ownership)}</span>` : "";
    const contact = [
      f.phone ? `☎ ${esc(f.phone)}` : "",
      f.openingHours ? `🕑 ${esc(f.openingHours)}` : "",
      f.website && /^https?:\/\//i.test(f.website) ? `<a href="${esc(f.website)}" target="_blank" rel="noopener">Website ↗</a>` : ""
    ].filter(Boolean).join("");
    return `<article class="card fac" id="fac-${esc(f.id)}">
      <div>
        <h3>${esc(f.name)}</h3>
        <div class="meta">
          <span class="badge">${esc(f.type)}</span>${own}
          ${f.emergency24h ? '<span class="badge er">24h emergency</span>' : ''}
          ${sourceBadge(f)}
          ${f.location || f.area ? `<span>· ${esc(f.location || f.area)}</span>` : ""}
        </div>
        ${f.about ? `<div class="small" style="margin-top:6px">${esc(f.about)}</div>` : ''}
      </div>
      <div class="dist">${d < 1 ? "&lt;1" : d.toFixed(d < 10 ? 1 : 0)}<small>km approx.</small></div>
      ${(f.services || []).length ? `<div class="tags">${f.services.map(s => `<span class="tag">${esc(s)}</span>`).join("")}</div>` : ""}
      ${contact ? `<div class="contact">${contact}${f.source === "osm" ? '<span>(from OpenStreetMap)</span>' : ''}</div>` : ""}
      <div class="actions">
        <a class="btn sm" href="${directionsUrl(f)}" target="_blank" rel="noopener">Directions ↗</a>
        ${ou ? `<a class="btn sm ghost" href="${ou}" target="_blank" rel="noopener">View or fix on OpenStreetMap ↗</a>` : ""}
      </div>
    </article>`;
  }).join("") + `<p class="tiny muted" style="margin:4px 2px">Facility data © <a href="https://www.openstreetmap.org/copyright" target="_blank" rel="noopener">OpenStreetMap contributors</a>.</p>`;
  renderMap(list);
}

function renderMap(list){
  const svg = $("#map"), W = 360, H = 300, here = [loc.lat, loc.lon];
  const kx = 111 * Math.cos(here[0] * Math.PI / 180);   // km per degree of longitude at this latitude
  const pts = list.slice(0, 60);
  let maxD = Math.max(1, ...pts.map(f => Math.max(Math.abs(f.lat - here[0]) * 111, Math.abs(f.lon - here[1]) * kx)));
  maxD = Math.min(maxD, radius);
  const R = Math.min(W, H) / 2 - 22;
  const sx = lon => W/2 + ((lon - here[1]) * kx) / maxD * (W/2 - 22), sy = lat => H/2 - ((lat - here[0]) * 111) / maxD * (H/2 - 22);
  const rings = [0.33, 0.66, 1].map(k => `<circle cx="${W/2}" cy="${H/2}" r="${k*R}" fill="none" stroke="#E3DDD0" stroke-dasharray="3 4"/><text x="${W/2+4}" y="${H/2-k*R+12}" font-size="10" fill="#8A9694">${(k*maxD*R/(W/2-22)).toFixed(1)} km</text>`).join("");
  const dots = pts.map(f => { const x = Math.max(8, Math.min(W-8, sx(f.lon))), y = Math.max(8, Math.min(H-8, sy(f.lat))); const c = f.emergency24h ? "#D9472F" : "#0F5C55";
    return `<g style="cursor:pointer" data-jump="${esc(f.id)}"><title>${esc(f.name)}</title><circle cx="${x}" cy="${y}" r="6" fill="${c}" stroke="#fff" stroke-width="2"/></g>`; }).join("");
  const label = loc.label.length > 32 ? loc.label.split(",")[0] : loc.label;
  svg.innerHTML = `<rect width="${W}" height="${H}" fill="#FBF9F4"/>${rings}
    <text x="${W-12}" y="18" text-anchor="end" font-size="11" fill="#8A9694">N ↑</text>${dots}
    <circle cx="${W/2}" cy="${H/2}" r="8" fill="#18282A"/><circle cx="${W/2}" cy="${H/2}" r="3" fill="#fff"/>
    <text x="${W/2}" y="${H/2+22}" text-anchor="middle" font-size="11.5" font-weight="700" fill="#18282A">${esc(label)}</text>
    <g font-size="10.5" fill="#5B6A68"><circle cx="16" cy="${H-30}" r="5" fill="#D9472F"/><text x="26" y="${H-26}">24h emergency</text><circle cx="16" cy="${H-14}" r="5" fill="#0F5C55"/><text x="26" y="${H-10}">Other</text></g>`;
}
$("#map").onclick = e => { const g = e.target.closest("[data-jump]"); if(!g) return; const el = document.getElementById("fac-" + g.dataset.jump); if(el){ el.scrollIntoView({ behavior:"smooth", block:"center" }); el.style.outline = "2px solid #0F5C55"; setTimeout(() => el.style.outline = "", 1600); } };

/* ---------- add facility ---------- */
$("#openAdd").onclick = () => { $("#addModal").classList.add("on"); $("#aState").textContent = ""; $("#aWhere").textContent = "It will be placed at the centre of your current search (" + loc.label + "), so add a street or landmark to help people find it."; };
$("#aCancel").onclick = () => $("#addModal").classList.remove("on");
$("#addModal").onclick = e => { if(e.target.id === "addModal") $("#addModal").classList.remove("on"); };
$("#aSave").onclick = async () => {
  const name = $("#aName").value.trim(); if(name.length < 3){ $("#aState").textContent = "Please enter the facility's name."; return; }
  const done = spinner($("#aSave")); $("#aState").textContent = "Saving…";
  try{
    await api("/api/facilities", { method:"POST", body:{
      name, type:$("#aType").value, ownership:$("#aOwn").value, lat:loc.lat, lon:loc.lon, areaLabel:loc.label.split(",")[0],
      location:$("#aAddr").value.trim(), emergency24h:$("#a24").checked,
      services:$("#aSvc").value.split(",").map(s => s.trim()).filter(Boolean) } });
    $("#addModal").classList.remove("on"); ["#aName","#aAddr","#aSvc"].forEach(s => $(s).value = ""); $("#a24").checked = false;
    toast("Facility added. Thank you!"); loadFacilities();
  }catch(e){ $("#aState").textContent = e.message; }
  finally{ done(); }
};

/* ---------- boot ---------- */
(async function boot(){
  try{ META = await api("/api/meta"); }
  catch(e){
    $("#srvOff").classList.add("on");
    $("#results").innerHTML = `<div class="card empty">${esc(NO_SERVER)}</div>`;
    $("#count").textContent = "";
    return;
  }
  if (!loc) loc = { label:META.defaultLocation.label, lat:META.defaultLocation.lat, lon:META.defaultLocation.lon };
  if (!META.radiiKm.includes(radius)) radius = 5;
  $("#radius").innerHTML = META.radiiKm.map(r => `<option value="${r}" ${r === radius ? "selected" : ""}>${r} km</option>`).join("");
  $("#aType").innerHTML = META.types.map(t => `<option>${esc(t)}</option>`).join("");
  renderLoc();
  await loadFacilities();
})();
