import http from 'k6/http';
import { check } from 'k6';

export const options = {
  vus: 20,
  duration: '30s',
  summaryTrendStats: ['avg', 'med', 'p(90)', 'p(95)', 'p(99)', 'max'],
};

const BASE = 'http://host.docker.internal:8080';
const params = {
  headers: { 'Content-Type': 'application/json', 'X-API-Key': 'dev-client-key' },
};

export default function () {
  const userId = 'user-' + Math.floor(Math.random() * 100000);
  const body = JSON.stringify({ flagKey: 'load-exp', userId: userId, attributes: { plan: 'free' } });
  const res = http.post(BASE + '/evaluate', body, params);
  check(res, { 'status is 200': (r) => r.status === 200 });
}