"""Optional Chromium smoke: run cloud_smoke.py first on a fresh disposable database, then this script (pip install playwright; playwright install chromium)."""
from playwright.sync_api import sync_playwright
import os
with sync_playwright() as p:
 browser=p.chromium.launch(executable_path=os.getenv('CHROMIUM_EXECUTABLE'),headless=True,args=['--no-sandbox','--disable-dev-shm-usage'])
 page=browser.new_page(viewport={'width':1440,'height':1000});errors=[];page.on('pageerror',lambda e:errors.append(str(e)))
 page.goto(os.environ.get('ROOMSYNC_TEST_URL','http://127.0.0.1:8080')+'/',wait_until='domcontentloaded',timeout=60000)
 page.get_by_text('Welcome home',exact=True).wait_for(timeout=60000)
 page.get_by_role('button',name='Explore sample workspace').click()
 page.get_by_text('Recommended for you',exact=True).wait_for(timeout=60000)
 page.get_by_role('button',name='Find flatmates',exact=True).click()
 page.get_by_text('Ranked by Python ML similarity',exact=True).wait_for(timeout=30000)
 page.locator('#search-profiles').fill('Isha')
 page.wait_for_timeout(1200);assert page.locator('.person-card').count()==1
 page.get_by_role('button',name='Plans & billing',exact=True).click()
 page.get_by_text('Free membership',exact=True).wait_for()
 page.get_by_role('button',name='Try Pro',exact=True).click()
 page.get_by_role('button',name='Activate demo',exact=True).click()
 page.get_by_text('Pro membership',exact=True).wait_for()
 page.screenshot(path='/tmp/roomsync-cloud-billing.png',full_page=True,animations='disabled')
 for width,height in [(390,844),(320,740),(768,1024)]:
  page.set_viewport_size({'width':width,'height':height});page.wait_for_timeout(300)
  assert page.evaluate('document.documentElement.scrollWidth<=window.innerWidth'),('Billing overflow',width)
 page.set_viewport_size({'width':1440,'height':1000})
 page.get_by_role('button',name='Sign out',exact=True).first.click()
 page.get_by_text('Welcome home',exact=True).wait_for()
 page.get_by_label('Email',exact=True).fill(os.environ['ADMIN_EMAIL'])
 page.get_by_label('Password',exact=True).fill(os.environ['ADMIN_PASSWORD'])
 page.get_by_role('button',name='Sign in',exact=True).click()
 page.get_by_role('heading',name='Admin panel',exact=True).wait_for(timeout=45000)
 page.get_by_text('Registered members',exact=True).wait_for()
 page.screenshot(path='/tmp/roomsync-cloud-admin.png',full_page=True,animations='disabled')
 page.get_by_role('tab',name='Users',exact=True).click()
 page.get_by_role('textbox',name='Search members').fill('Alice')
 page.get_by_text('Alice',exact=True).first.wait_for()
 page.get_by_role('tab',name='Listing review',exact=True).click()
 page.get_by_text('Alice room',exact=True).wait_for()
 for width,height in [(390,844),(320,740),(768,1024)]:
  page.set_viewport_size({'width':width,'height':height});page.wait_for_timeout(300)
  assert page.evaluate('document.documentElement.scrollWidth<=window.innerWidth'),('Admin overflow',width)
 assert not errors,errors
 print('PASS: public login, demo workspace, ML search, demo subscription, member/admin navigation and responsive billing/admin at 320–1440px.')
 browser.close()
