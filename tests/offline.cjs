const assert = require('node:assert/strict');
const { chromium } = require('playwright');

async function run(base) {
    const browser = await chromium.launch({ executablePath: process.env.CHROME_BIN });
    try {
        const external = [];
        const assets = new Set();
        async function open(width, role) {
            const context = await browser.newContext({
                viewport: { width, height: 900 }, serviceWorkers: 'block'
            });
            await context.route('**/*', route => {
                if (new URL(route.request().url()).origin === base) return route.continue();
                external.push(route.request().url());
                return route.abort();
            });
            const page = await context.newPage();
            page.on('response', response => {
                if (response.ok()) assets.add(new URL(response.url()).pathname);
            });
            await page.goto(base + '/#/login');
            await page.locator('#offer-accept').click();
            await page.locator('#login-email').fill(role + '@dormhub.test');
            await page.locator('#login-password').fill(process.env['DEMO_' + role.toUpperCase() + '_PASSWORD']);
            await page.locator('#login-submit').click();
            await page.waitForURL('**/#/home');
            await page.goto(base + '/#/news');
            return page;
        }

        const admin = await open(1280, 'admin');
        await admin.getByText('+ Добавить').click();
        await admin.locator('#news-title').fill('Собрание этажа');
        await admin.locator('#news-content').fill('Обсудим дежурства в четверг в 18:00.');
        await admin.locator('#submit-news-btn').click();
        const article = admin.locator('article').filter({ hasText: 'Собрание этажа' });
        await article.getByText('Изменить').click();
        await admin.locator('#news-content').fill('Обсудим дежурства в четверг в 19:00.');
        await admin.locator('#submit-news-btn').click();
        await article.getByText(/19:00/).waitFor();

        const student = await open(390, 'student');
        await student.locator('#news-search').fill('ДЕЖУРСТВА');
        await student.locator('article').getByText(/19:00/).waitFor();
        assert.equal(await student.locator('.delete-news-btn').count(), 0);
        await student.locator('#news-search').fill('библиотека');
        await student.getByText(/ничего не найдено/).waitFor();
        await student.getByRole('button', { name: 'Открыть меню' }).click();
        await student.getByText('Правила', { exact: true }).click();
        await student.getByRole('heading', { name: /Правила проживания/ }).waitFor();

        await student.getByRole('button', { name: 'Открыть меню' }).click();
        await student.getByRole('link', { name: 'Оплата', exact: true }).click();
        await student.getByText('Начисления появятся после принятия приглашения и назначения платы.').waitFor();
        const exampleRequests = [];
        const record = request => exampleRequests.push(request.url());
        student.on('request', record);
        await student.getByRole('button', { name: 'Показать оплату' }).click();
        await student.getByRole('button', { name: 'Отмена' }).click();
        await student.getByRole('button', { name: 'Показать оплату' }).click();
        await student.getByRole('button', { name: 'Подтвердить учебную оплату' }).click();
        await student.getByRole('heading', { name: 'Учебная оплата завершена' }).waitFor();
        assert.ok(await student.evaluate(() => document.documentElement.scrollWidth <= innerWidth));
        await student.getByRole('button', { name: 'Начать заново' }).click();
        await student.getByRole('heading', { name: 'Учебный счёт' }).waitFor();
        student.off('request', record);
        assert.deepEqual(exampleRequests, []);
        assert.equal(await admin.getByRole('link', { name: 'Оплата', exact: true }).count(), 0);

        admin.once('dialog', dialog => dialog.accept());
        await article.getByText('Удалить').click();
        await article.waitFor({ state: 'detached' });
        await student.route('**/api/news', route => route.abort());
        await student.goto(base + '/#/news');
        await student.getByText(/Не удалось загрузить новости/).waitFor();
        assert.deepEqual(external, []);
        for (const file of ['css/bootstrap.min.css', 'js/bootstrap.bundle.min.js']) {
            assert.ok(assets.has('/webjars/bootstrap/5.3.3/' + file), file);
        }
        console.log('PASS: локальный Bootstrap, публикация, поиск, меню и ошибка API. Внешних запросов: 0.');
    } finally {
        await browser.close();
    }
}

run(process.argv[2]).catch(error => {
    console.error(error);
    process.exitCode = 1;
});
