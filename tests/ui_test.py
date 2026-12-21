from playwright.sync_api import sync_playwright
from pathlib import Path
import time, os
with sync_playwright() as p:
    browser=p.chromium.launch(executable_path=os.getenv('ROOMSYNC_CHROMIUM') or None,headless=True,args=['--no-sandbox','--disable-dev-shm-usage'])
    page=browser.new_page(viewport={'width':1440,'height':1000},device_scale_factor=1)
    errors=[];page.on('pageerror',lambda e:errors.append(str(e)))
    page.goto(os.getenv('ROOMSYNC_TEST_URL','http://127.0.0.1:8080')+'/',wait_until='domcontentloaded',timeout=60000)
    page.get_by_text('Recommended for you',exact=True).wait_for(timeout=60000)
    page.locator('.person-card').first.wait_for(timeout=30000)
    assert page.locator('.person-card').count()==3
    page.get_by_role('button',name='Save profile',exact=True).first.click()
    page.get_by_text('Profile saved',exact=True).wait_for()
    page.get_by_role('button',name='Saved profiles',exact=False).first.click()
    page.locator('.person-card').first.wait_for()
    assert page.locator('.person-card').count()==1
    page.get_by_role('button',name='View profile',exact=True).first.click()
    page.get_by_text('Compatibility breakdown').wait_for()
    assert page.locator('.factor').count()==8
    page.get_by_role('button',name='Close dialog').click()
    page.get_by_role('button',name='Connect',exact=True).first.click()
    page.get_by_role('textbox',name='Message',exact=True).wait_for()
    page.get_by_role('textbox',name='Message',exact=True).fill('Checking the messaging flow.')
    page.get_by_role('button',name='Send message').click()
    page.get_by_text('Checking the messaging flow.',exact=False).first.wait_for()
    page.get_by_role('button',name='House agreements',exact=True).click()
    page.get_by_role('button',name='New agreement',exact=True).click()
    page.get_by_label('Draft title').fill('My test agreement')
    page.get_by_role('button',name='Save draft').click()
    page.get_by_text('My test agreement',exact=True).wait_for()
    page.get_by_role('button',name='Overview',exact=True).click()
    page.get_by_text('Recommended for you',exact=True).wait_for()
    for width,height in [(1024,900),(768,1024),(390,844),(320,740)]:
        page.set_viewport_size({'width':width,'height':height})
        page.wait_for_timeout(300)
        assert page.evaluate('document.documentElement.scrollWidth <= window.innerWidth'),f'Horizontal overflow {width}'
        if width==390:
            page.get_by_role('button',name='Open menu').click()
            page.get_by_role('button',name='Find flatmates',exact=True).click()
            page.get_by_text('Ranked by preference alignment').wait_for()
            assert page.evaluate('document.documentElement.scrollWidth <= window.innerWidth')
            page.get_by_role('button',name='Open menu').click()
            page.get_by_role('button',name='Overview',exact=True).click()
    assert not errors,errors
    print('PASS: Chromium desktop and mobile interactions; 1440, 1024, 768, 390, 320 px layouts without horizontal overflow; no JS errors.')
    browser.close()
