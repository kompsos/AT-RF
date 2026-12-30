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
chmod 755 /new/usr/bin/package /new/usr/bin/service /new/usr/bin/system /new/usr/lib/atrf/setup /new/usr/bin/desktop /new/etc/init.d/crond /new/usr/bin/driver /new/usr/bin/disk /new/etc/init.d/S96disk2 /new/usr/bin/hardware /new/usr/bin/minestone-help /new/usr/lib/atrf/run /new/usr/lib/atrf/autologin /new/etc/init.d/S95atrf
sed -i -e '/^tty1/d' -e 's#^console::respawn:.*#console::respawn:/sbin/getty -n -l /usr/lib/atrf/autologin -L console 0 screen#' /new/etc/inittab
ln -s /mnt/atrf/ports /new/ports
chroot /new /usr/bin/tcc -o /usr/lib/atrf/desktop /usr/share/desktop/desktop.c
chroot /new /usr/bin/tcc -o /usr/bin/caves /usr/share/desktop/caves.c
sync
umount /old
umount /new
echo BUILD-OK
