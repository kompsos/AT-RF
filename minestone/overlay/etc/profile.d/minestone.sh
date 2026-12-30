[ -n "$IN_WINDOW" ] || stty rows 25 cols 80 2>/dev/null
export PS1='\u@\h:\w\$ '
alias ll='ls -l'
# Programs that other mods bring
export PATH="$PATH:/mnt/atrf/programs"
