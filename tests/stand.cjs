// End-to-end exercise of the isolated Docker stand. Only synthetic .test addresses.
const { chromium } = require('playwright');
const assert = require('node:assert/strict');
const fs = require('node:fs');
const os = require('node:os');
const dir = os.homedir() + '/.config/dormhub/stand';
const base = 'https://localhost:8443';
const mail = 'http://127.0.0.1:8025/api/v1';
const password = fs.readFileSync(dir+'/settings','utf8').match(/^STAND_ADMIN=(.+)$/m)[1];
const studentPassword = fs.readFileSync(dir+'/settings','utf8').match(/^STAND_STUDENT=(.+)$/m)[1];
const out = 'target/stand-screens';
fs.mkdirSync(out,{recursive:true});
const shot = (page, name) => page.screenshot({path:out+'/'+name+'.png',fullPage:true});
async function run() {
 const browser = await chromium.launch({executablePath:process.env.CHROME_BIN});
 try {
    async function open(path) {
        const page = await browser.newPage({ignoreHTTPSErrors:true,viewport:{width:1160,height:770},locale:'ru-RU'});
        page.setDefaultTimeout(7500);
        await page.route('**/*', route => new URL(route.request().url()).origin === base ? route.continue() : route.abort());
        await page.goto(base+'/#/'+path);
        await page.locator('#offer-accept').click();
        return page;
    }
    const admin = await open('login');
    const login = async (p,email,pass) => {
        await p.fill('#login-email',email);
        await p.fill('#login-password',pass);
        await p.click('#login-submit');
        await p.waitForURL('**/#/home');
    };
    await login(admin,'admin@dormhub.test',password);
    await admin.goto(base+'/#/housing');
    const panel = admin.locator('.ledger');
    await panel.getByText(/Записи|условиям нет/).waitFor();
    const invite=admin.locator('.housing-actions form').first();
    const bill=admin.locator('.housing-actions form').last();
    const stamp = Date.now().toString(36);
    for(const [name,amount] of [['volkova','1500'],['sokolov','1650.50']]) {
        const email = name+'.'+stamp+'@example.test';
        const s = await open('register');
        await s.fill('[name=email]',email);
        await shot(s,'register');
        await s.getByText('Получить ссылку').click();
        await s.getByText(/Если адрес свободен/).waitFor();
        const messages = await (await fetch(mail+'/messages')).json();
        const msg = messages.messages.find(m=>m.To.some(r=>r.Address===email));
        assert.ok(msg);
        const text = (await (await fetch(mail+'/message/'+msg.ID)).json()).Text;
        const href = text.match(/https:\/\/localhost:8443\/#\/confirm\?token=[\w-]+/)[0];
        await s.goto(href);
        await s.fill('[name=password]',studentPassword);
        await s.locator('#app form button').click();
        await login(s,email,studentPassword);
        await invite.locator('input').fill(email);
        await invite.locator('button').click();
        await invite.getByText(/Приглашение доступно/).waitFor();
        await s.goto(base+'/#/housing');
        const accept = s.getByText('Принять приглашение жильца');
        await accept.waitFor();
        await shot(s,'accept');
        await accept.click();
        await s.getByText('Приглашение принято.').waitFor();
        await bill.locator('[name=email]').fill(email);
        await bill.locator('[name=period]').fill('2026-12');
        await bill.locator('[name=amount]').fill(amount);
        await bill.locator('button').click();
        await panel.getByText(email,{exact:true}).waitFor();
        await s.getByText(/Перейти к оплате проживания/).click();
        await s.getByText('Проживание за 2026-12').waitFor();
        await shot(s,'pay');
        await s.getByText('Показать оплату').click();
        await s.getByText('Подтвердить учебную оплату').click();
        await s.getByText('Учебная оплата завершена').waitFor();
        await shot(s,'example');
        await s.close();
    }
    await shot(admin,'ledger');
    await panel.locator('[name=email]').fill('VOLKOVA.'+stamp);
    await panel.locator('[name=period]').fill('2026-12');
    await panel.locator('select').selectOption('OPEN');
    await panel.getByText('Показать').click();
    await panel.getByText('Записи 1–1 из 1').waitFor();
    assert.match(await panel.locator('dd').first().textContent(),/1\s500,00/);
    await admin.setViewportSize({width:390,height:850});
    assert.ok(await admin.evaluate(()=>document.documentElement.scrollWidth <= innerWidth));
    await shot(admin,'mobile');
    await panel.getByText('Сбросить').click();
    await panel.locator('tbody tr').nth(1).waitFor();
    console.log('PASS: HTTPS, Mailpit, две регистрации, приглашения, начисления, оплата, реестр, фильтры, ширина 390 px');
 } finally { await browser.close(); }
}
run().catch(e=>{console.error(e.message.replace(/token=[\w-]+/g,'token=...'));process.exitCode=1;});
