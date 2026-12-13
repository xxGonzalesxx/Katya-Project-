import { api } from '../api.js';
import { escapeHtml } from '../ui.js';

const states = { OPEN: 'К оплате', PENDING: 'Ожидает подтверждения', PAID: 'Оплачено', CLOSED: 'Заказ закрыт' };
const rubles = new Intl.NumberFormat('ru-RU', { style: 'currency', currency: 'RUB' });
const money = value => rubles.format(value / 100);

export function renderLedger(section) {
    section.innerHTML = `
        <h2 class="h3">Реестр начислений</h2>
        <form class="ledger-filter">
            <label>Почта жильца<input type="search" class="form-control" name="email" placeholder="Часть адреса" maxlength="255"></label>
            <label>Месяц<input type="month" class="form-control" name="period"></label>
            <label>Статус<select class="form-select" name="state"><option value="">Все статусы</option>
                ${Object.entries(states).map(([v, s]) => `<option value="${v}">${s}</option>`).join('')}
            </select></label>
            <button class="btn btn-primary">Показать</button>
            <button type="button" class="btn btn-link">Сбросить</button>
        </form>
        <div role="status" class="my-3"></div><div class="ledger-result"></div>`;
    const form = section.querySelector('form');
    const status = section.querySelector('[role=status]');
    const result = section.querySelector('.ledger-result');
    let filters = new URLSearchParams();
    let request = 0;
    async function load(page = 0) {
        const id = ++request;
        const params = new URLSearchParams(filters);
        params.set('page', page);
        status.textContent = 'Загрузка…';
        result.replaceChildren();
        try {
            const data = await api.get('/housing/admin/bills?' + params);
            if (id !== request) return;
            const {rows, count, pageSize, total, paid, outstanding} = data;
            status.textContent = count ? `Записи ${page * pageSize + 1}–${page * pageSize + rows.length} из ${count}` :
                'Начислений по выбранным условиям нет.';
            if (!count) return;
            result.innerHTML = `
                <dl class="ledger-totals">
                    <div><dt>Начислено</dt><dd>${money(total)}</dd></div>
                    <div><dt>Оплачено</dt><dd>${money(paid)}</dd></div>
                    <div><dt>Осталось оплатить</dt><dd>${money(outstanding)}</dd></div>
                </dl>
                <table aria-label="Начисления за проживание">
                    <thead><tr><th>Жилец</th><th>Месяц</th><th>Сумма</th><th>Статус</th></tr></thead>
                    <tbody>${rows.map(b => `<tr>
                        <th scope="row">${escapeHtml(b.email)}</th>
                        <td>${escapeHtml(b.period)}</td><td>${money(b.kopecks)}</td>
                        <td><span class="ledger-state ${escapeHtml(b.state)}">${escapeHtml(states[b.state])}</span></td>
                    </tr>`).join('')}</tbody>
                </table>`;
            if (count > pageSize) {
                for (const [label, target] of [['Назад', page-1], ['Далее', page+1]]) {
                    const button = document.createElement('button');
                    button.className = 'btn btn-outline-secondary me-2 mt-3';
                    button.textContent = label;
                    button.disabled = target < 0 || target * pageSize >= count;
                    button.onclick = () => load(target);
                    result.append(button);
                }
            }
        } catch (error) {
            if (id === request) status.textContent = error.message;
        }
    }
    form.onsubmit = event => {
        event.preventDefault();
        filters = new URLSearchParams(new FormData(form));
        load();
    };
    form.querySelector('[type=button]').onclick = () => { form.reset(); form.requestSubmit(); };
    load();
    return () => load();
}
