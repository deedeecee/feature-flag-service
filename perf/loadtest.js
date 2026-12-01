// Usage (flag "load-exp" must exist; see README, "Measured Performance"):
//   docker run --rm -i grafana/k6 run - < perf/loadtest.js
//   docker run --rm -i grafana/k6 run --vus 100 --duration 30s - < perf/loadtest.js
// Use a different key with:  docker run --rm -i grafana/k6 run -e API_KEY=my-key - < perf/loadtest.js
import http from 'k6/http';
import { check } from 'k6';

export const options = {
  vus: 20,
  duration: '30s',
  summaryTrendStats: ['avg', 'med', 'p(90)', 'p(95)', 'p(99)', 'max'],
};

const BASE = 'http://host.docker.internal:8080';
const params = {
  headers: {
    'Content-Type': 'application/json',
    'X-API-Key': __ENV.API_KEY || 'dev-client-key',
  },
};

export default function () {
  const userId = 'user-' + Math.floor(Math.random() * 100000);
  const body = JSON.stringify({ flagKey: 'load-exp', userId: userId, attributes: { plan: 'free' } });
  const res = http.post(BASE + '/evaluate', body, params);

  const ok = check(res, { 'status is 200': (r) => r.status === 200 });
  if (!ok) {
    // Print the reason for every failed request so errors can be diagnosed.
    console.log('FAILED status=' + res.status + ' error=' + res.error + ' code=' + res.error_code
      + ' duration_ms=' + Math.round(res.timings.duration) + ' body=' + String(res.body).substring(0, 200));
  }
}
