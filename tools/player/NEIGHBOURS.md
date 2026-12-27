# Automatic neighbours

`neighbours.py` plays three ordinary accounts by fixed rules, without any AI. They are company for a player who is
mostly alone on a server.

| Style | HQ compared to you | Power compared to you | Likes | Logins |
| --- | --- | --- | --- | --- |
| `hunter` | up to 1 level above | up to 110 % | fighting zombies | 8, 12, 16, 19 and 21 h |
| `gatherer` | at most the same | up to 100 % | gathering | 9, 13, 18 and 22 h |
| `easygoing` | 2 levels below | up to 80 % | a bit of both | 11 and 20 h |

The limits stop HQ upgrades and training. Buildings, research and heroes also count as power, so it can end up a little higher.
Every login starts up to 50 minutes later and lasts about ten minutes. A login missed while the machine was off is skipped.

The neighbours never attack players, nests or outposts and write nothing in the chat. You can attack their gathering marches at once
and their bases when the beginner protection is over, after 7 days or at HQ 10. In their first session they move close to you.

## Install

Any small Linux machine with systemd, Python 3.11 or newer and access to the game server over HTTPS will do. It needs no open ports. Create an
invite code for three players in the game, then run as root:

```bash
curl -fsSLO https://raw.githubusercontent.com/nexus421/Ruinborn/master/tools/player/ruinborn.py
curl -fsSLO https://raw.githubusercontent.com/nexus421/Ruinborn/master/tools/player/neighbours.py
python3 neighbours.py setup
```

It asks for the server address, your player name, the invite code and three names. The passwords are random and stay in
`/etc/ruinborn-neighbours`, readable by root only. The sessions run as a temporary user without rights.

- Watch: `journalctl -u 'ruinborn-neighbour@*' -f`
- Next logins: `systemctl list-timers 'ruinborn-neighbour@*'`
- Update: download both files again and run `python3 neighbours.py setup`
- Pause: `systemctl disable --now ruinborn-neighbour@{hunter,gatherer,easygoing}.timer`, the setup command starts them again

Did you rename yourself? Then change `RUINBORN_OWNER` in the three files in `/etc/ruinborn-neighbours`. If a container refuses the sandbox
with `status=226/NAMESPACE`, enable `security.nesting` for it.
