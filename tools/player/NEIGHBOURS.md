# Automatic neighbours

`neighbours.py` plays five ordinary accounts by fixed rules, without any AI. They are company for a player who is
mostly alone on a server.

| Style | HQ compared to you | Power compared to you | Likes | Logins |
| --- | --- | --- | --- | --- |
| `hunter` | up to 1 level above | up to 110 % | fighting zombies | 8, 12, 16, 19 and 21 h |
| `gatherer` | at most the same | up to 100 % | gathering | 9, 13, 18 and 22 h |
| `easygoing` | 2 levels below | up to 80 % | a bit of both | 11 and 20 h |
| `builder` | 1 level below | up to 90 % | building and research | 10, 15 and 21 h |
| `nightowl` | at most the same | up to 100 % | zombies and gathering | 17, 20 and 22 h |

The limits stop HQ upgrades and training. Buildings, research and heroes also count as power, so it can end up a little higher.
Every login starts up to 50 minutes later and lasts about ten minutes. A login missed while the machine was off is skipped.

The neighbours never choose players, nests, outposts or the boss as a target and write nothing in the chat. If you send a gathering march
to a field one of them is already heading for, your marches fight for it like all others. You can attack their gathering marches at once
and their bases when the beginner protection is over, after 7 days or at HQ 10.

The first three live close to you. When you move more than 25 tiles away, they follow as soon as their marches are home. The builder and the
nightowl live anywhere and change their place about twice a year. Every move costs a relocation voucher, without one they stay. The
middle of the map opens at HQ 8 and HQ 14, until then they come as close as they may.

## Install

Any small Linux machine with systemd, Python 3.11 or newer and access to the game server over HTTPS will do. It needs no open ports. Create an
invite code for five players in the game, then run as root:

```bash
curl -fsSLO https://raw.githubusercontent.com/nexus421/Ruinborn/master/tools/player/ruinborn.py
curl -fsSLO https://raw.githubusercontent.com/nexus421/Ruinborn/master/tools/player/neighbours.py
python3 neighbours.py setup
```

It asks for the server address, your player name, the invite code and five names. Then every neighbour plays one round as a trial, and the
last line says whether everything works. Running it again is safe, existing accounts stay. The passwords are random and stay in
`/etc/ruinborn-neighbours`, readable by root only. The sessions run as a temporary user without rights.

- Watch: `journalctl -u 'ruinborn-neighbour@*' -f`
- Next logins: `systemctl list-timers 'ruinborn-neighbour@*'`
- Update: download both files again and run `python3 neighbours.py setup`. New styles only need an invite code and a name.
- Pause: `systemctl disable --now ruinborn-neighbour@{hunter,gatherer,easygoing,builder,nightowl}.timer`, the setup command starts them again

Did you rename yourself? Then change `RUINBORN_OWNER` in the files in `/etc/ruinborn-neighbours`. If a container refuses the sandbox
with `status=226/NAMESPACE`, enable `security.nesting` for it.
