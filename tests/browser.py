"""Проверка интерфейса в Chromium или Edge. Для --write нужен отдельный стенд Compose."""
import sys
from functional import BASE, DEMO
import os

base = BASE[:-5]
def sign_in(client):
    token = client.get(BASE + "auth/session").json()["csrf"]
    headers = {"X-CSRF-TOKEN": token}
    response = client.post(BASE + "auth/login", data={"login": "admin", "password": os.environ["APP_ADMIN_PASSWORD"]}, headers=headers)
    assert response.ok, response.status
    return headers

from pathlib import Path
from playwright.sync_api import sync_playwright
if '--isolated' not in sys.argv: raise SystemExit('Нужен изолированный стенд на порту 18080')
write='--write' in sys.argv
out=Path('.codex/tmp/screens')
out.mkdir(exist_ok=True,parents=True)
with sync_playwright() as pw:
    browser=pw.chromium.launch(channel=os.getenv("BROWSER_CHANNEL","msedge") or None,headless=True,args=['--use-fake-device-for-media-stream','--use-fake-ui-for-media-stream'])
    page=browser.new_page(viewport={'width':1440,'height':1000})
    page.set_default_timeout(30000)
    errors=[]
    page.on('pageerror',lambda e: errors.append(str(e)))
    page.on('console',lambda msg: errors.append(msg.text[:240]) if msg.type=='error' else None)
    headers=sign_in(page.request)
    page.goto(base,wait_until='networkidle')
    def btn(name):
        return page.get_by_role('button',name=name,exact=True)
    def click(name):
        btn(name).last.click()
    def snap(name,element=None):
        page.wait_for_timeout(320)
        page.evaluate('document.fonts.ready')
        (element or page).screenshot(path=str(out/(name+'.png')),animations='disabled')
    assert page.locator('.card').count()==12, page.locator('body').inner_text()
    for w,h in [(1440,1000),(1280,900),(1024,768),(768,1024),(390,844),(320,620)]:
        page.set_viewport_size(dict(width=w,height=h))
        snap(str(w))
        assert page.evaluate('document.documentElement.scrollWidth <= window.innerWidth')
    page.set_viewport_size(dict(width=1440,height=1000))
    page.locator('summary').click()
    snap('profile',page.locator('header'))
    page.keyboard.press('Escape')
    click('Верх')
    assert page.locator('.card').count()==3
    page.get_by_label('Поиск вещей').fill('свитер')
    assert page.locator('.card').count()==1
    click('Очистить поиск')
    click('Все вещи')
    click('Фильтры')
    snap('filters',page.locator('dialog'))
    click('Закрыть')
    click('Добавить вещь')
    snap('add',page.locator('dialog'))
    click('Сделать фото')
    page.locator('video').wait_for()
    click('Назад')
    page.locator("input[type=file]").first.set_input_files(DEMO/'01.png')
    btn('Сохранить вещь').wait_for()
    snap('editor',page.locator('dialog'))
    if write:
        page.get_by_label('Название').fill('Тестовая футболка')
        click('Сохранить вещь')
        page.get_by_text('Тестовая футболка',exact=True).wait_for()
        assert page.locator('.card').count()==1
        click('В избранное — Тестовая футболка')
        page.locator('.like[aria-pressed=true]').wait_for()
        page.reload(wait_until='networkidle')
        page.locator('.cardBody').click()
        click('Удалить вещь')
        click('Удалить')
        page.get_by_text('Добавьте первую вещь').wait_for()
        page.locator('summary').click()
        click('Демо-гардероб')
        page.locator('.cardBody').first.wait_for()
    else: click('Закрыть')
    click('Собрать образ')
    click('Концерт')
    snap('events',page.locator('dialog'))
    click('Собрать образ')
    btn('Сохранить образ').wait_for()
    pic=page.locator('.lookPicture')
    pic.evaluate('(el)=>el.decode()')
    assert pic.evaluate('e=>[e.naturalWidth,e.naturalHeight]')==[1000,1400]
    snap('look',page.locator('dialog'))
    with page.expect_download() as downloading:
        page.get_by_role('link',name='Скачать коллаж').click()
    assert downloading.value.path().stat().st_size>50000
    if write:
        page.set_viewport_size(dict(width=390,height=844))
        snap('look-mobile')
        assert page.locator('dialog').evaluate('d=>d.scrollWidth<=d.clientWidth')
        page.set_viewport_size(dict(width=1440,height=1000))
    if write:
        # Изменения в образах и покупках не должны перечитывать все списки.
        reloads = []
        def check_reload(request):
            if request.method == 'GET' and request.url.split('?')[0] in (
                    BASE + 'items', BASE + 'looks', BASE + 'purchases'):
                reloads.append(request.url)
        page.on('request', check_reload)
        click('В покупки')
        btn('В списке').wait_for()
        click('Сохранить образ')
        page.get_by_text('Образ сохранён').wait_for()
        click('Закрыть')
        click('Образы')
        page.locator('.saved').first.wait_for()
        page.locator('.savedLook').first.evaluate('(el)=>el.decode()')
        snap('saved')
        page.locator('.saved').first.click()
        click('Удалить образ')
        click('Удалить')
        page.get_by_text('Сохраните первый образ').wait_for()
        # Детерминированное представление карточек независимо от доступа тестовой машины к магазину.
        from time import time
        from urllib.parse import parse_qs, urlparse
        searches = []
        stores = ['Ozon', 'Wildberries']
        def available(route):
            params = parse_qs(urlparse(route.request.url).query)
            shop = params.get("store", [stores[0]])[0]
            searches.append(shop)
            if len(searches) == 1:
                route.fulfill(json={
                    'marketplace':shop, 'stores':stores, 'search':'https://www.ozon.ru/search/?text=test',
                    'query':'тест', 'neural':False, 'choices':[],
                    'pause':{'verificationRequired':True, 'retryAt':int(time()*1000)+1200},
                })
                return
            if shop == 'Wildberries':
                route.fulfill(json={
                    'marketplace':shop, 'stores':stores, 'search':'https://www.wildberries.ru/catalog/0/search.aspx',
                    'query':'тест','neural':False,'choices':[],
                })
                return
            route.fulfill(json={
                'marketplace':shop,'stores':stores,'search':'https://www.ozon.ru/search/?text=test',
                'query':'тест','neural':True,'checkedAt':'2026-01-01T10:00:00Z',
                'choices':[{'name':'Тестовая вещь для проверки отображения предложений',
                            'url':'https://www.ozon.ru/product/42/','price':3000,'rating':4.8}],
            })
        page.route('**/api/purchases/matches?*',available)
        click('Покупки')
        page.get_by_text('Ozon просит пройти проверку').wait_for()
        btn('Проверить снова').wait_for()
        assert searches == ['Ozon']
        click('Проверить снова')
        page.locator('.marketChoices a').first.wait_for()
        click('Wildberries')
        page.get_by_text('Искать на Wildberries').wait_for()
        click('Ozon')
        page.locator('.marketChoices a').first.wait_for()
        assert searches == ['Ozon', 'Ozon', 'Wildberries', 'Ozon']
        page.get_by_text('Найти аналоги').first.wait_for()
        assert 'Выбор нейросети' in page.locator('.marketChoices').first.inner_text()
        for width in (320,390,768,1024):
            page.set_viewport_size(dict(width=width,height=820))
            assert page.evaluate('document.documentElement.scrollWidth <= window.innerWidth')
        page.set_viewport_size(dict(width=1440,height=1000))
        snap('shop')
        snap('shoprow',page.locator('.purchaseList'))
        page.get_by_role('checkbox').check()
        page.locator('.bought').wait_for()
        page.locator('.marketChoices a').first.wait_for(state='detached')
        page.unroute('**/api/purchases/matches?*',available)
        click('Убрать из покупок')
        page.get_by_text('Список пока пуст').wait_for()
        assert not reloads, reloads
    assert not errors,errors
    browser.close()
    print('Browser checks passed',base)
