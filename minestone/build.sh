#!/bin/sh
# Runs inside the stock Linux image. Makes a bigger disk, copies the system over
# and turns it into Microbloc Minestone. Started by MinestoneBuilder.
set -e
mke2fs -L minestone /dev/vdb > /dev/null
mkdir -p /new /old
mount -t ext2 /dev/vdb /new
mount --bind / /old
cp -a /old/. /new/
rmdir /new/new /new/old
mkdir -p /new/root/unused
mv /new/etc/profile.d/01_init_tag_* /new/etc/init.d/S01hostname /new/root/unused/
rm -r /new/root/unused
(cd /mnt/atrf/overlay && find . -type d) | while read -r d; do mkdir -p "/new/$d"; done
(cd /mnt/atrf/overlay && find . -type f) | while read -r f; do cat "/mnt/atrf/overlay/$f" > "/new/$f"; done
chmod 755 /new/usr/bin/print /new/usr/bin/when /new/usr/bin/automation /new/etc/init.d/automation /new/usr/bin/package /new/usr/bin/service /new/usr/bin/system /new/usr/lib/atrf/setup /new/usr/lib/atrf/upgrade /new/usr/bin/desktop /new/etc/init.d/crond /new/usr/bin/driver /new/usr/bin/disk /new/etc/init.d/S96disk2 /new/usr/bin/hardware /new/usr/bin/minestone-help /new/usr/lib/atrf/run /new/usr/lib/atrf/autologin /new/etc/init.d/S95atrf /new/etc/init.d/S92network /new/etc/init.d/sharing /new/usr/bin/network /new/usr/bin/dial /new/usr/bin/radio /new/usr/bin/tv /new/usr/bin/files /new/usr/bin/mail /new/usr/bin/open /new/usr/lib/atrf/share-files /new/usr/lib/atrf/share-mail
mkdir -p /new/srv/files /new/var/mail
rm -f /new/etc/hosts
ln -s /mnt/atrf/net/hosts /new/etc/hosts
sed -i -e '/^tty1/d' -e 's#^console::respawn:.*#console::respawn:/sbin/getty -n -l /usr/lib/atrf/autologin -L console 0 screen#' /new/etc/inittab
ln -s /mnt/atrf/ports /new/ports
ln -s /mnt/atrf/drives /new/drives
chroot /new /usr/bin/tcc -o /usr/lib/atrf/desktop /usr/share/desktop/desktop.c
chroot /new /usr/bin/tcc -o /usr/lib/atrf/radio-screen /usr/share/desktop/radio.c
chroot /new /usr/bin/tcc -o /usr/lib/atrf/tv-screen /usr/share/desktop/tv.c
chroot /new /usr/bin/tcc -o /usr/bin/caves /usr/share/desktop/caves.c
chroot /new /usr/bin/tcc -o /usr/bin/play /usr/share/songs/play.c
chroot /new /usr/bin/tcc -o /usr/bin/view /usr/share/desktop/view.c
chroot /new /usr/bin/tcc -I/usr/share/towav -o /usr/bin/towav /usr/share/towav/towav.c
rm -r /new/usr/share/towav # Large, and only needed here.
rm -f /new/usr/bin/unzip /new/usr/bin/zip
chroot /new /usr/bin/tcc -o /usr/bin/unzip /usr/share/desktop/zip.c
ln -s unzip /new/usr/bin/zip
cat /mnt/atrf/released > /new/usr/lib/atrf/released
# MinestoneBuilder adds the fingerprints of this system to the list, for the upgrades that come after it.
sed '/^case "$1" in/,$d' /new/usr/lib/atrf/upgrade > /tmp/upgrade
(. /tmp/upgrade; prints /new) | sed 's/^/FINGERPRINT /'
sync
umount /old
umount /new
echo BUILD-OK
