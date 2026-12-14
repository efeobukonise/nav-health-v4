# Nav Health

A web app that finds health-care facilities near any place in the world.

- Search any town, city or address, or use your current location.
- See nearby hospitals, clinics, doctors, pharmacies, dentists and laboratories, nearest first, within 2, 5, 10 or 20 km.
- Filter by type, 24-hour emergency and public/private ownership.
- Directions to any facility (opens Google Maps), plus a small map of the results.
- The emergency number for the country being searched (91 countries).
- Add a facility that is missing.

All of the main logic is written in Java (object-oriented, no external libraries). The page is HTML and CSS with a small JavaScript file that sends the user's actions to the Java server and shows the results.

## Run it

Needs Java 17 or newer.

- Windows: double-click `run.bat`
- macOS / Linux: `./run.sh`

Then open http://localhost:8080.

Optional, before running: set your email so OpenStreetMap knows who is using its service.

```
set NAV_CONTACT=you@example.com      (Windows)
export NAV_CONTACT=you@example.com   (macOS / Linux)
```

## Put it online (Render)

1. Push this folder to GitHub, with `render.yaml` and `Dockerfile` at the top of the repository.
2. On render.com: New → Blueprint → pick the repository.
3. Enter `NAV_CONTACT` when asked, then deploy.

## Where the data comes from

- **Places** (the list that appears when you search a city): OpenStreetMap's Nominatim service.
- **Facilities and the country of a point**: OpenStreetMap's Overpass service.
- **A checked list of 21 Lagos facilities** in `FacilityRepository.java`, and facilities added by users (saved to `data/facilities.json`).
- **Emergency numbers**: Wikipedia, "List of emergency telephone numbers" (December 2026).

OpenStreetMap's public servers are shared, so the app follows their usage rules: it identifies itself, waits one second between place searches, caches results and limits live facility searches per day (`NAV_OVERPASS_DAILY_LIMIT`, default 100).

Facility data © OpenStreetMap contributors (ODbL).

## Project layout

```
src/main/java/com/nav/health/
  App.java                       starts the server, API routes, serves the page
  Json.java                      JSON reader and writer
  Geo.java                       default location, types, distances, haversine formula
  model/Facility.java            one facility (record)
  store/JsonFileStore.java       saves lists to JSON files
  store/FacilityRepository.java  Lagos list + user-added facilities
  service/OsmService.java        OpenStreetMap place and facility search
  service/FacilitySearchService.java  merges, filters and sorts facilities
  service/EmergencyNumbers.java  emergency numbers by country
src/main/resources/static/       index.html, style.css, app.js, config.js
```

## API

| Method | Path | Purpose |
|---|---|---|
| GET | `/api/meta` | Default location, distances, facility types |
| GET | `/api/places?q=` | Find a place by name |
| GET | `/api/facilities?lat=&lon=&radius=&q=&types=&emergency=&ownership=` | Facilities near a point, the country and its emergency number |
| POST | `/api/facilities` | Add a facility |

## Settings

| Variable | Default | Purpose |
|---|---|---|
| `PORT` | `8080` | Port to listen on |
| `NAV_DATA_DIR` | `./data` | Folder for `facilities.json` |
| `NAV_CONTACT` | – | Email sent to OpenStreetMap |
| `NAV_OVERPASS_DAILY_LIMIT` | `100` | Live facility searches per day |
| `NAV_NOMINATIM_URL`, `NAV_OVERPASS_URL` | public servers | Other OpenStreetMap servers |
| `NAV_ALLOWED_ORIGIN` | `*` | Website allowed to call the API (if the page is hosted separately) |

This app gives general information, not medical advice. Confirm details with each facility.
