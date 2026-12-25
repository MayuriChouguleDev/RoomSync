"""Operator-run CI gate for a pre-existing private Render service. No credentials in GitHub."""
import argparse, json, os, re, subprocess, urllib.parse, urllib.request

branch = "feature/roomsync-private-visits-20261224"
repo = "MayuriChouguleDev/RoomSync"
parser = argparse.ArgumentParser()
parser.add_argument("sha")
parser.add_argument("--promote-private", action="store_true")
args = parser.parse_args()
if not re.fullmatch("[a-f0-9]{40}", args.sha):
    parser.error("Supply a full reviewed commit SHA")
def git(*cmd):
    return subprocess.check_output(["git", *cmd], text=True).strip()
if git("remote","get-url","origin") != f"https://github.com/{repo}.git":
    raise SystemExit("Unexpected repository")
if git("merge-base", args.sha, "origin/"+branch) != args.sha:
    raise SystemExit("Not on the staging branch")
query=urllib.parse.urlencode(dict(head_sha=args.sha,branch=branch,event="push"))
api=f"https://api.github.com/repos/{repo}/actions/workflows/verify.yml/runs?{query}"
with urllib.request.urlopen(api,timeout=20) as response:
    runs=json.load(response)["workflow_runs"]
if not runs or runs[0]["head_sha"]!=args.sha or runs[0]["conclusion"]!="success":
    raise SystemExit("No passing acceptance run for this revision")
print("Verified", runs[0]["html_url"])
if args.promote_private:
    hook=urllib.parse.urlsplit(os.environ["ROOMSYNC_PRIVATE_DEPLOY_HOOK"])
    if (hook.scheme!="https" or hook.netloc!="api.render.com" or
        hook.path!="/deploy/"+os.environ["ROOMSYNC_PRIVATE_SERVICE_ID"] or
        set(urllib.parse.parse_qs(hook.query))!={"key"}):
        raise SystemExit("Check the dedicated private service hook")
    class NoRedirect(urllib.request.HTTPRedirectHandler):
        def redirect_request(self,*args):return None
    try:
        url=hook.geturl()+"&ref="+args.sha
        with urllib.request.build_opener(NoRedirect).open(url,data=b"",timeout=30) as response:
            print("Deploy request returned HTTP",response.status,"Verify service health and revision.")
    except Exception:
        raise SystemExit("Deploy request failed. Inspect private service events.") from None
else:
    print("Dry run only")
