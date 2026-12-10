# Companion 1.0.4

Mod Fabric 1.21.1 thêm một NPC hình người đồng hành như một người chơi thật: đi theo, bơi lặn dưới nước, bảo vệ bạn, tự ăn khi đói, nhặt đồ, né lava/vực, **tự đặt block bắc cầu và leo bậc khi gặp chướng ngại**, **tự đào xuyên tường chắn đường bằng đúng dụng cụ**, **tự thoát khỏi hố 2 block và kẹt dưới nước**, tự chế rìu – cúp – xẻng – cần câu – kiếm và **cầm dụng cụ trên tay**, chặt cây, đào đá, đào kim cương, trồng trọt, câu cá, xây chỗ trú ẩn và xin tài nguyên qua chat bằng lựa chọn bấm được. Bản này thêm **nghề nuôi gia súc: cầm đúng thức ăn của từng con để dụ, mở cổng dắt vật nuôi vào chuồng có sẵn hoặc tự xây chuồng 7×7 chậm từng block như người chơi, chế dây kéo khi cần, cho ăn để sinh sản và giữ đàn 6 con trưởng thành**, **chiến đấu với cả creeper, đánh trả bất kỳ ai tấn công chủ nhân và gọi các NPC trong bán kính 10 block tới hỗ trợ**, **bảng quản lý nhiều đồng hành mở bằng phím C** (gọi từng con, đổi tên, xem nhiệm vụ, lệnh hàng loạt, xếp hàng/chia ra), **mỗi NPC spawn ra tự nhận một tên ngẫu nhiên khác nhau hiện trên đầu**, **tự chuyển sang trạng thái chiến đấu khi bị tấn công hoặc thấy quái áp sát rồi quay lại việc đang làm**, **tab Khác** có ô tìm kiếm lọc ngay khi gõ, **máy trạng thái AI 16 trạng thái**, nhiệm vụ phụ (tuần tra, canh gác, khám phá, ngủ, về nhà, rương, lò nung), **animation theo hành động** và **tính cách + hội thoại tiếng Việt/English có ghi nhớ**. Tất cả chức năng và lệnh đều nằm trong file README này.

## Cài đặt

- Minecraft Java 1.21.1
- Fabric Loader 0.16.5 trở lên
- Fabric API 0.107.0+1.21.1

Bỏ file `Companion-1.21.1-1.0.4.jar` trong `build/libs` vào thư mục `mods`.

## Bắt đầu

1. Vào nhóm **Spawn Eggs** trong Creative, lấy **Companion Spawn Egg** (trứng xanh viền vàng).
2. Chuột phải xuống đất để đặt bạn đồng hành. Nó nhận bạn làm chủ ngay khi đặt và **tự bốc một tên ngẫu nhiên** (An, Bảo, Linh, Minh...) hiện trên đầu, nên đặt bao nhiêu con cũng không bị trùng tên. Chat xác nhận kèm đúng tên đó.
3. Chuột phải vào bạn đồng hành để mở **bảng mệnh lệnh**.
4. Giữ **Shift + chuột phải** vào bạn đồng hành để đưa nguyên stack đồ trên tay chính cho nó.
5. Ném đồ ra đất (phím Q) — đồng hành sẽ tự nhặt ngay, kể cả khi item còn thời gian chờ nhặt.

Nếu chơi Survival, dùng lệnh `/companion spawn` (cần op hoặc cheats).

## Bảng điều khiển

Bảng có nền bo góc tối, dải nhấn xanh, hàng tim/máu và bánh mì/đói kiểu vanilla, kèm dòng trạng thái AI hiện tại. Ngay dưới tiêu đề là **hai tab**: **Mệnh lệnh** và **Khác** — bấm để đổi tab, bảng giữ nguyên tên đang gõ và từ khóa tìm kiếm. Tab **Mệnh lệnh** có **ô đổi tên** và **nút ngôn ngữ chat**; bên dưới là 12 thẻ mệnh lệnh xếp 2 cột × 6 hàng, mỗi thẻ có icon vật phẩm, viền sáng cho mệnh lệnh đang chọn và mô tả ngắn ở dưới. Mô tả của **Đi Câu Cá** và **Xây Chỗ Trú** chuyển màu vàng để làm hướng dẫn.

| Nút | Việc làm |
| --- | --- |
| Đi Theo | Bám theo chủ nhân, đánh trả kẻ tấn công chủ nhân |
| Đứng Yên | Ở yên một chỗ, không đi dạo ngẫu nhiên, vẫn tự vệ |
| Không Chiến Đấu | Chỉ đi theo, không bao giờ tấn công |
| Chiến Đấu | Chủ động săn quái gần đó **kể cả creeper**; không có kiếm thì tự chế bàn chế tạo và rèn kiếm |
| Chặt Cây | Tự chế rìu rồi chặt log gần đó vào túi; tay không thì đấm log trước để lấy gỗ |
| Đào Đá | Tự chế cúp, đào đá; chưa có cúp thì chặt cây gần đó lấy gỗ chế cúp; hết đá quanh đó thì tự đào bậc thang xuống |
| Đào Kim Cương | Tự chế cúp, đào xuống, nhặt sắt để lên cúp sắt rồi tìm kim cương |
| Trồng Trọt | Thu hoạch cây chín, trồng lại, gieo hạt lên đất trống |
| Đi Câu Cá | Tìm bờ nước, tự chế cần câu (3 que + 2 dây), quăng phao và nhặt cá/rác/kho báu |
| Xây Chỗ Trú | Dựng nhà kiểu nhà dân làng 5×5: tường 2 block, cửa mở 1×2, 3 cửa sổ, mái dốc bậc thang; đặt từng block chậm như người chơi, thiếu khối thì hỏi bạn trên chat |

Bốn nút phụ xếp 2×2: **Quay Về Đây** (dịch chuyển đồng hành tới cạnh bạn), **Nhận Đồ Trên Tay** (lấy stack đang cầm ở tay chính), **Mở Kho Đồ** (mở 27 ô túi của đồng hành để xem, lấy hoặc cất đồ) và **Cất vào rương** (đi cất tài nguyên vào rương gần bạn nhất).

### Tab Khác – danh sách chức năng ngoài lề

Tab **Khác** gom mọi lệnh phụ vào một chỗ:

- **Ô tìm kiếm** ở trên cùng: danh sách **lọc dần theo từng ký tự ngay khi bạn gõ** (`o` → `ob` → `obs` → `obsidian` càng ngắn danh sách), khớp id, câu lệnh, từ khóa **và tên lệnh đã dịch**, không phân biệt dấu (gõ `hoa` vẫn khớp `hoà`, `dao` khớp `đào`) và hiểu cả tiếng Việt lẫn English. Xóa hết ô tìm kiếm để xem lại toàn bộ 24 dòng.
- **Danh sách 24 dòng**, mỗi dòng có icon, tên lệnh và gợi ý ngắn. Bấm vào dòng là gửi đúng câu lệnh đó cho đồng hành; bảng đóng lại để bạn thấy câu trả lời trong chat.
- **Lăn chuột** trong danh sách để cuộn (có thanh cuộn bên phải).
- **Ô nhắn tự do** ở dưới: gõ bất kỳ câu gì rồi bấm **Gửi** hoặc nhấn Enter. Đồng hành hiểu lệnh và câu hỏi bằng tiếng Việt/English (xem mục *Tính cách & hội thoại*).

| Dòng trong tab Khác | Câu lệnh gửi đi | Việc làm |
| --- | --- | --- |
| PvP với tôi | `pvp with me` | Đấu tập nhẹ với bạn, dừng khi máu bạn ≤ 6 |
| Dừng PvP | `stop pvp` | Kết thúc trận đấu tập |
| Tìm hoa | `find flowers` | Đi tìm và nhặt hoa gần đó |
| Tìm block đang nhìn | `find block` | Nhìn vào block rồi bấm; nó đi tìm đúng loại đó |
| Đào obsidian | `obsidian` | Chỉ cần gõ `obsidian`; cần cúp kim cương, tự nhắc nếu thiếu |
| Tuần tra | `patrol` | Đi vòng quanh khu vực |
| Canh gác khu này | `guard this area` | Giữ vị trí và đánh quái lại gần |
| Khám phá | `explore` | Đi dạo tìm vùng mới |
| Đi ngủ | `sleep` | Tìm giường và ngủ |
| Về nhà | `go home` | Quay về chỗ trú đã xây |
| Chăn nuôi | `raise animals` | Dụ gia súc bằng đúng thức ăn, đưa vào chuồng (có sẵn hoặc tự xây), cho ăn sinh sản, giữ 6 con |
| Ngồi xuống | `sit down` | Ngồi nghỉ tại chỗ |
| Đứng dậy | `stand up` | Đứng lên tiếp tục |
| Dùng rương | `use chest` | Tới rương gần nhất, đọc đồ và cất khối dư |
| Dùng lò nung | `use furnace` | Nấu quặng bằng than/plank |
| Đặt block | `place block` | Đặt block đang cầm trước mặt |
| Mở/đóng cửa | `toggle door` | Đổi trạng thái cửa gần nhất |
| Trồng trọt | `farm crops` | Chuyển sang mệnh lệnh Trồng Trọt |
| Chăn nuôi | `raise animals` | Nuôi gia súc: dụ bằng đúng thức ăn, dắt vào chuồng hoặc xây chuồng, cho ăn sinh sản, giữ 6 con |
| Tấn công mob | `attack mobs` | Chuyển sang mệnh lệnh Chiến Đấu |
| Nhặt đồ rơi | `pick up items` | Chuyển sang Đi Theo và nhặt đồ |
| Trạng thái | `status` | Báo trạng thái AI, mệnh lệnh, nhiệm vụ, đói, máu, túi |
| Ngày hay đêm | `day or night` | Cho biết đang ngày hay đêm |
| Tính cách | `personality` | Giới thiệu tên và tính cách |

## Quản lý nhiều đồng hành – phím C

Khi có từ 1 đồng hành trở lên, nhấn **C** để mở **bảng quản lý** thay vì phải chuột phải từng con. Bảng liệt kê mọi đồng hành của bạn trong bán kính 512 block, **gần nhất trước**, tối đa 32 dòng và tự làm mới mỗi 0,5 giây trong lúc mở nên trạng thái/nhiệm vụ luôn đúng.

- **Mỗi dòng** hiện tên, trạng thái AI + **nhiệm vụ đang làm**, mệnh lệnh, máu, độ đói, khoảng cách tới bạn và icon dụng cụ đang cầm.
- **6 nút trên mỗi dòng:** **Gọi** (dịch chuyển đồng hành đó tới cạnh bạn), **Xếp** (xếp riêng nó vào hàng trước mặt), **Yên** (ra lệnh Đứng Yên), **Theo** (đi theo bạn), **Lệnh** (chọn riêng mọi nhiệm vụ) và **Tên** (mở ô đổi tên + ngôn ngữ chat ngay tại chỗ; **Enter** lưu, **Esc** hủy).
- **7 lệnh hàng loạt** áp cho tất cả đồng hành của bạn: **Theo tôi**, **Đứng yên**, **Chiến đấu**, **Thụ động**, **Xếp hàng**, **Chia ra**, **Gọi tất cả về**. **Xếp hàng** đặt các NPC thành nhiều hàng, tối đa 5 NPC mỗi hàng, hàng đầu cách bạn 3 block, các cột thẳng nhau và quay mặt về phía bạn. **Chia ra** rải đều thành vòng tròn bán kính 4,5 block quanh bạn. Cả hai tự dò chỗ đứng an toàn (không lava/lửa/magma, có nền và 2 block không khí) rồi khóa đội hình bằng chế độ Đứng Yên.
- **Cuộn chuột** để xem thêm; **C** hoặc **Esc** để đóng. HUD góc trái tự ẩn khi bảng đang mở.

> Phím mặc định là **C**. Có thể đổi trong **Options → Controls → Key Binds → Companion**. Nếu bản cũ đã lưu phím F, đổi phím mở bảng quản lý sang C hoặc nhấn Reset cho mục này. Khi đang gõ tên, phím C vẫn nhập chữ bình thường.

## Máy trạng thái AI

Đồng hành tự tính lại trạng thái mỗi tick từ mệnh lệnh, nhiệm vụ phụ, mục tiêu chiến đấu, máu và môi trường. Trạng thái hiện trên HUD, trong bảng điều khiển và qua `/companion info`.

| Trạng thái | Khi nào |
| --- | --- |
| **Idle** (Nhàn rỗi) | Không có việc, đứng chờ gần chủ nhân |
| **Follow** (Đi theo) | Đang di chuyển bám theo chủ nhân |
| **Patrol** (Tuần tra) | Nhiệm vụ tuần tra quanh khu vực |
| **Guard** (Canh gác) | Nhiệm vụ canh gác một điểm |
| **Combat** (Chiến đấu) | Đang đánh quái, bảo vệ chủ nhân hoặc đấu tập |
| **Farming** (Trồng trọt) | Mệnh lệnh Trồng Trọt |
| **Mining** (Đào mỏ) | Đào đá/kim cương hoặc tìm quặng |
| **Building** (Xây dựng) | Đang xây chỗ trú |
| **Gathering** (Thu thập) | Nhặt hoa/gỗ, mở rương, dùng lò, câu cá |
| **Exploring** (Khám phá) | Nhiệm vụ khám phá |
| **Sleeping** (Đang ngủ) | Đang nằm trên giường |
| **Eating** (Đang ăn) | Đang ăn khi đói hoặc đang ăn hồi máu giữa trận |
| **Fleeing** (Chạy trốn) | Máu ≤ 40% và có quái gần; chạy xa 14 block rồi ăn hồi máu, đủ 70% thì quay lại đánh |
| **Returning Home** (Về nhà) | Nhiệm vụ quay về chỗ trú |
| **Chopping** (Chặt cây) | Đang chặt thân/nhánh cây |
| **Raising animals** (Chăn nuôi) | Nhiệm vụ chăn nuôi: dụ, dắt, xây chuồng, cho ăn, lọc đàn |

Thứ tự ưu tiên: ngủ → đấu tập → chạy trốn → ăn → chiến đấu → nhiệm vụ phụ → mệnh lệnh chính → đi theo → nhàn rỗi. Khi bị tấn công, nó luôn bỏ việc đang làm để đánh trả trước.

## Animation

Model dùng hình người chuẩn nhưng đổi tư thế theo trạng thái, có **nội suy mượt** nên không bị giật khi chuyển hành động:

- **Đứng nghỉ:** thở nhẹ, hai tay lệch nhau, đầu quay theo hướng nhìn và đảo mắt quan sát.
- **Đi bộ / chạy / chạy nhanh:** chân tay vung theo tốc độ; khi chạy nhanh thân người nghiêng 4° về trước.
- **Nhảy / rơi:** hai tay giơ cao, chân co khi đang ở trên không.
- **Bơi:** khi ngập đầu, thân nằm ngang, đầu ngẩng nhìn về trước, tay quạt nước và chân đạp so le; tư thế chỉ bật khi thật sự bơi/lặn, không bật khi chỉ lội nước nông.
- **Leo / bám tường:** hai tay vươn lên bám, chân đạp so le.
- **Tấn công:** tay phải vung theo đòn đánh, thân xoay theo mục tiêu; khi trúng đòn thân nghiêng nhẹ.
- **Đỡ đòn:** hai tay đưa ra trước, thân hơi cúi.
- **Ăn / uống:** tay phải đưa lên miệng, đầu cúi nhẹ, nhai nhịp nhàng.
- **Đào / chặt / xây:** tay phải vung cúp/rìu theo nhịp, đầu cúi nhìn khối, thân hơi nghiêng.
- **Trồng trọt:** hai tay thay phiên cúi xuống đất.
- **Ngủ:** nằm trên giường theo hướng gối (vanilla pose).
- **Ngồi:** hai chân gập về trước, hạ thấp người, tay đặt nhẹ.
- **Cầm vật phẩm:** rìu/cúp/kiếm/cần câu/khối đang cầm **hiện rõ trên tay** (cả tay chính lẫn tay phụ); tay phải nâng nhẹ khi cầm dụng cụ, kể cả lúc đứng yên.

## Tính cách & hội thoại

Mỗi đồng hành có **tên riêng** — spawn ra là được đặt **tên ngẫu nhiên** ngay, đổi lúc nào trong tab Mệnh lệnh hoặc `/companion rename` — và một trong bốn **tính cách**: **Vui vẻ**, **Điềm tĩnh**, **Gan lì**, **Tò mò**. Tính cách đổi câu chào, câu nói lúc rảnh và câu nhắc ban đêm; đổi bằng `/companion personality cheerful|calm|bold|curious` và được lưu vào NBT.

- **Chào hỏi & trả lời:** gõ `chào`, `hello`, `tên gì`, `trạng thái`, `mấy giờ`, `tính cách`, `cảm ơn`... Nó trả lời theo đúng tính cách và ngôn ngữ chat đã chọn.
- **Hiểu lệnh tự nhiên:** `pvp với tôi`, `dừng pvp`, `tìm hoa`, `kiếm gỗ`, `đào obsidian`, `tìm block này` (nhìn vào block), `tuần tra`, `canh gác`, `khám phá`, `đi ngủ`, `về nhà`, `ngồi`, `đứng dậy`, `mở cửa`, `dùng rương`, `dùng lò`, `đặt block`, `trồng trọt`, `chăn nuôi`, `nuôi gia súc`, `đi theo`, `đứng yên`, `chiến đấu`... Có thể dùng tiếng Anh tương đương (`raise animals`, `ranch`).
- **Ghi nhớ hội thoại:** lưu **6 lượt gần nhất** (câu bạn nói, câu trả lời, chủ đề) vào NBT. Hỏi `tại sao` hoặc `nói lại` để nó nhắc chủ đề trước; khi không hiểu, nó gợi ý dựa trên chủ đề gần nhất.
- **Chủ động nói:** khi máu thấp, đói, trời tối hoặc đứng cạnh bạn lâu, nó tự nhắn một câu ngắn. Có **cooldown 2–3,5 phút** và chỉ nói khi bạn ở trong 16 block, nên không spam chat.
- **Song ngữ:** theo ngôn ngữ chat của đồng hành (Tự động/Tiếng Việt/English). Câu trả lời, gợi ý và thông báo đều đổi theo lựa chọn này.

### Đổi tên

- Mỗi đồng hành mới spawn đã có sẵn **tên ngẫu nhiên** (32 tên ngắn Việt: An, Bảo, Bình, Chi, Dũng, Giang, Hà, Hải, Hân, Hiếu, Hùng, Khánh, Lan, Linh, Long, Mai, Minh, My, Nam, Ngân, Nga, Phong, Quân, Sơn, Tâm, Thảo, Thư, Trang, Trung, Tú, Vy, Yến). Nó tự né tên của các đồng hành đang ở gần; nếu quanh đó đã dùng hết 32 tên thì thêm số (ví dụ `Minh 407`).
- Tên luôn **hiện trên đầu** kể cả trước khi bạn mở bảng, và được lưu vào NBT.
- Gõ tên mới vào ô **Tên đồng hành** rồi bấm **Xong** hoặc nhấn Esc để lưu. Tên tối đa 24 ký tự, tự bỏ ký tự màu/điều khiển.
- Để trống rồi lưu sẽ **bốc lại một tên ngẫu nhiên mới** thay vì quay về "Companion".
- Tên hiện trên đầu nhân vật, trong chat và trên HUD góc trái màn hình.
- Lệnh tương đương: `/companion rename <tên...>`, gõ trống để đổi sang tên ngẫu nhiên khác.

### Chọn ngôn ngữ chat

- Bấm nút cạnh ô tên để chuyển vòng: **Tự động → Tiếng Việt → English**.
- **Tự động** lấy theo ngôn ngữ game của chính bạn (client), nên người chơi Việt nhận chat tiếng Việt mà không cần chỉnh gì.
- Ngôn ngữ chỉ ảnh hưởng câu chat của đồng hành (hỏi tài nguyên, xin phép rương, thông báo), không ảnh hưởng tên vật phẩm do game hiển thị.
- Lệnh tương đương: `/companion language auto|vi|en`.

### Điều khiển từ xa

- Lệnh và bảng mệnh lệnh hoạt động trong bán kính **512 block** quanh bạn (trước đây là 64).
- **Quay Về Đây** / `/companion recall` dịch chuyển đồng hành từ xa về cạnh bạn.
- Mệnh lệnh gửi từ bảng vẫn được server kiểm tra chủ sở hữu và khoảng cách.

## Lệnh

```mcfunction
/companion spawn                       # triệu hồi đồng hành và nhận bạn làm chủ
/companion mode <mode>                 # đổi mệnh lệnh cho đồng hành gần nhất
/companion follow|stay|passive|fight|chop|mine|diamond|farm|fish|shelter
/companion ask <câu...>                # nói chuyện tự nhiên (như ô nhắn trong tab Khác)
/companion say <câu...>                # như ask
/companion seek <target>               # tìm hoa, gỗ, obsidian, kim cương, sắt, than, đá, đất, cát
                                       # chat cũng nhận tên trần: "obsidian", "kim cương", "oak log"
/companion pvp                         # đấu tập với bạn (như "pvp với tôi")
/companion patrol|guard|explore        # nhiệm vụ tuần tra / canh gác / khám phá
/companion sleep|home|sit|stand|stop   # ngủ / về nhà / ngồi / đứng dậy / dừng mọi việc
/companion ranch                       # chăn nuôi (như "chăn nuôi" / "raise animals")
/companion chest|furnace               # quản lý rương / dùng lò nung
/companion personality <type>          # cheerful, calm, bold hoặc curious
/companion rename <tên...>             # đổi tên (có dấu cách), để trống để bốc tên ngẫu nhiên mới
/companion language auto|vi|en         # ngôn ngữ chat của đồng hành
/companion answer <id> <lựa_chọn>      # trả lời câu hỏi trong chat (nút chat tự chạy lệnh này)
/companion recall                      # gọi mọi đồng hành của bạn về cạnh (bán kính 512)
/companion dismiss                     # giải tán đồng hành gần nhất và làm rơi toàn bộ túi
/companion info                        # xem tên, ngôn ngữ, mệnh lệnh, trạng thái AI, tính cách, đói, máu, túi
/companion list                        # liệt kê đồng hành trong bán kính 512 block
/companion mode_all <mode>             # đổi mệnh lệnh cho mọi đồng hành trong bán kính 512
/companion recall_all                  # như recall, gọi tất cả về
```

Các mode hợp lệ: `follow`, `stay`, `passive`, `fight`, `woodcut`, `mine_stone`, `mine_diamond`, `farm`, `fish`, `shelter`.

## Chat có lựa chọn bấm được

Đồng hành tự nhắn trong chat khi cần bạn quyết định. Mỗi lựa chọn là chữ có màu, bấm vào là chạy `/companion answer <id> <lựa chọn>`; rê chuột lên sẽ thấy gợi ý và câu lệnh.

### Xin tài nguyên để xây chỗ trú

Khi chọn **Xây Chỗ Trú** mà túi không đủ khối, đồng hành hỏi:

```
Linh: Tôi cần thêm 32 khối (gỗ, đá hoặc đất) để dựng chỗ trú. Bạn chọn giúp tôi nhé?
  [Tự kiếm & xây]  [Lấy từ rương]  [Đợi đã]
```

- **Tự kiếm & xây**: tự chặt cây/đào đất đá quanh đó trong bán kính 12 block rồi xây.
- **Lấy từ rương**: tìm rương/thùng gần đó trong bán kính 16 block để lấy vật liệu.
- **Đợi đã**: tạm dừng; sau khoảng 2 phút nếu vẫn thiếu khối thì hỏi lại.

Nếu trong túi đã có đủ khối (gỗ, gỗ ván, đá, đất, cát, sỏi...), nó **bắt tay xây ngay, không hỏi** — nhưng vẫn giữ nhịp chậm như người chơi: đi tới chỗ đứng ngoài nhà, nhìn vào ô, vung tay, đặt **một** block rồi nghỉ vài tick mới làm tiếp. Nếu đã có nhà, nó quay lại sửa những block bị phá thay vì xây nhà mới.

### Mượn đồ trong rương

Khi lấy vật liệu từ rương:

- Vật phẩm **do chính đồng hành kiếm được** (nó từng chặt/đào/bắt được loại đó, hoặc tự chế gỗ ván): lấy luôn, không hỏi.
- Vật phẩm **do người khác bỏ vào**: hỏi bạn trước:

```
Linh: Trong rương có Oak Planks ×12 mà không phải do tôi kiếm. Tôi lấy nhé?
  [Cho phép]  [Không]
```

- **Cho phép**: chỉ lấy đúng số khối còn thiếu cho căn nhà, rồi xây tiếp.
- **Không**: không đụng vào rương đó; ghi nhớ rương bị từ chối khoảng 2 phút rồi tự đi kiếm vật liệu khác.

### Xin nguyên liệu rèn kiếm

Ở chế độ **Chiến Đấu**, nếu không có kiếm và không đủ nguyên liệu, đồng hành nhắc trong chat (tối đa mỗi 2 phút): cần 2 gỗ ván/đá/sắt/kim cương tùy bậc kiếm và 1 que. Bạn chỉ cần Shift + chuột phải để đưa đồ.

## Hành vi sinh tồn

- **Đói và ăn:** độ đói 0–20. Đói giảm khi đi lại/chiến đấu. Khi đói ≤ 14 và có thức ăn trong túi, nó dừng lại ăn món bổ dưỡng nhất. Đói 0 sẽ mất máu dần; từ 18 trở lên tự hồi máu — và hồi nhanh gấp 4 lần (1 máu mỗi 25 tick) khi đang rút lui.
- **Tự mặc giáp:** không cần mệnh lệnh. Cứ 2 giây nó soát túi và mặc mảnh giáp tốt nhất cho từng ô **đầu / ngực / chân / giày** (ưu tiên độ bảo vệ, sau đó độ bền); mảnh đang mặc kém hơn được cất lại vào túi chứ không mất. Giáp hiện rõ trên model như người chơi, kể cả khi đang chạy, ăn hay vung kiếm.
- **Rút lui, ăn hồi máu rồi tiếp tục chiến:** khi máu ≤ 40% (8/20) mà có quái hoặc mục tiêu trong 24 block, nó bỏ đòn và chạy ngược hướng nguy hiểm tới chỗ đứng an toàn cách quái **ít nhất 14 block**. Chỗ trú được chọn theo hình quạt hai bên hướng chạy (cách 14–18 block), bỏ qua chỗ có lava hoặc không đứng được; kẹt đường quá 1 giây thì nhảy khẩn cấp một lần. Đủ xa, nó đứng lại ăn món bổ dưỡng nhất trong túi, **mỗi miếng hồi thêm 2 máu**; quái áp sát dưới 7 block thì bỏ ăn, chạy tiếp. Khi máu đạt 70% (14/20) nó quay lại đánh **đúng mục tiêu cũ**. HUD hiện **Fleeing** lúc chạy và **Eating** lúc ăn máu; nó nhắc chat "Tôi yếu quá, chạy trước nhé!" tối đa mỗi phút.
- **Túi 27 ô:** đồ chặt/đào/nhặt được đều vào túi. Khi chết hoặc bị giải tán, toàn bộ túi rơi ra.
- **Nhặt đồ:** tự nhặt item rơi trong bán kính 10 block nếu túi còn chỗ. Đồ **bạn vừa ném ra** được nhặt ngay lập tức, bỏ qua thời gian chờ nhặt của item. Ở chế độ Đứng Yên nó không rời vị trí để nhặt.
- **Né nguy hiểm:** kiểm tra lava, lửa, lửa linh hồn, magma và vực sâu 3 block trước mỗi bước đi; gặp nguy hiểm thì dừng, chờ đường khác. Trước khi dịch chuyển khẩn cấp, nó luôn thử tự đặt block để vượt hố hoặc tường chắn. Khi bị kẹt thật sự hoặc cách chủ nhân hơn 40 block, nó mới dịch chuyển tới chỗ an toàn cạnh bạn.
- **Chiến đấu:** máu 20, sát thương 4, tầm theo dõi 32. Đánh trả kẻ tấn công mình hoặc chủ nhân, không bao giờ đánh chủ nhân. Chế độ Chiến Đấu chủ động săn quái trong 16 block, **kể cả creeper**.
- **Bảo vệ chủ nhân trước mọi kẻ tấn công:** bất kỳ ai đánh chủ nhân — zombie, skeleton, creeper hay **người chơi khác** — trong 32 block đều bị đồng hành đánh trả ngay (trừ chế độ Không Chiến Đấu). Chủ nhân không bao giờ bị nhắm vào.
- **NPC gần đó hỗ trợ trong bán kính 10 block:** khi một đồng hành vào trận (bị đánh, chủ bị đánh, hoặc quái/creeper áp sát), nó **gọi mọi đồng hành khác trong 10 block** cùng nhắm vào kẻ địch đó. Đồng hành đang ngủ, đang rút lui vì máu yếu hoặc ở chế độ Không Chiến Đấu không bị kéo vào.
- **Tự vào trận khi quái áp sát:** ngoài việc đánh trả sau khi bị đánh, đồng hành còn tự quét quái trong **12 block** (Đứng Yên: **7 block**) mỗi tick và **chuyển ngay sang trạng thái Chiến đấu** khi thấy zombie/husk/skeleton... đi tới, không cần bạn ra lệnh. Nó cũng canh **9 block quanh chủ nhân** khi đang ở gần bạn (trong 12 block; trừ Đứng Yên), nên một con zombie tiến lại gần bạn từ phía sau vẫn bị chặn trước khi kịp đánh. Máu yếu thì vẫn ưu tiên rút lui như cũ. **Creeper cũng kích hoạt chiến đấu** như zombie, và chế độ **Không Chiến Đấu** là ngoại lệ duy nhất: nó không bao giờ tự đánh. Mệnh lệnh bạn chọn **không bị thay đổi** — HUD chỉ đổi trạng thái sang **Chiến đấu**, xong trận nó quay lại đúng việc đang làm (trồng trọt, đào, câu cá...).
- **Tự chế kiếm khi chiến đấu:** nếu tay không có kiếm, cứ 2 giây nó kiểm tra lại. Nó ưu tiên lấy kiếm có sẵn trong túi; nếu không có, nó **đặt bàn chế tạo** cạnh mình (dùng bàn có sẵn trong túi, hoặc 4 gỗ ván) rồi rèn kiếm bậc cao nhất có nguyên liệu: gỗ → đá → sắt → kim cương (mỗi kiếm cần 2 nguyên liệu + 1 que). Không đủ chỗ đặt bàn thì vẫn chế được kiếm và cầm lên tay.
- **Tự chế rìu/cúp/xẻng:** chặt cây cần rìu, đào đá/kim cương cần cúp, xúc đất/cát/sỏi nhanh hơn bằng xẻng. Đồng hành tự biến log thành gỗ ván và gậy, rồi chế dụng cụ gỗ → đá → sắt → kim cương theo nguyên liệu trong túi (rìu/cúp: 3 nguyên liệu + 2 gậy; xẻng: 1 nguyên liệu + 2 gậy). **Tay không vẫn làm việc:** chọn Chặt Cây khi chưa có rìu thì nó đấm log bằng tay, lấy gỗ rồi tự chế rìu; chọn Đào Đá khi chưa có cúp thì nó chặt cây gần đó trước, chế cúp rồi mới đào — không còn đứng im từ chối mệnh lệnh. Dụng cụ **hiện rõ trên tay** (render cả tay chính lẫn tay phụ), vung tay, phát hạt và âm thanh khi đào; bị mòn theo số block phá.
- **Làm việc:** quét mục tiêu trong 16 block ngang, ±8 block dọc, tránh block cạnh lava, bỏ qua mục tiêu không tới được, và **không đào đúng block đang đứng lên** để khỏi tự rơi xuống hố của mình. Thời gian phá block theo độ cứng và tốc độ dụng cụ. Cây trồng chín được thu hoạch rồi trồng lại nếu còn hạt.
- **Tự đào đường xuống:** ở chế độ Đào Đá/Đào Kim Cương, khi quanh đó không còn mục tiêu, nó tự đào bậc thang 2 block cao xuống dần, nhặt đá và quặng dọc đường, dừng khi gặp lava/nước hoặc gần đáy thế giới. Đào Kim Cương dừng lại khi thấy quặng sắt/kim cương trong 16 block.
- **Leo xuống vực:** khi bạn tụt xuống vực mà không có đường đi bộ, nó đi tới mép và tự đặt block làm bậc xuống từng block một (dirt, cobblestone, gỗ ván, log...). Hết block hoặc bí đường thì tự dịch chuyển an toàn tới cạnh bạn.
- **Tự bắc cầu và leo bậc:** khi theo bạn mà phía trước là hố/vực hay tường cao không có đường vòng, nó lấy block trong túi — hoặc biến log thành gỗ ván trước — rồi **đặt từng block một như người chơi**: bắc một dải cầu qua hố, hoặc đặt block ngay dưới chân để tự nâng mình lên bậc cao hơn. Bậc chỉ cao 1 block thì nó nhảy thẳng lên không tốn block. Nó không đặt vào lava/nước, không đặt ngoài giới hạn trời/đáy; hết block hoặc bị chặn hoàn toàn thì mới dùng dịch chuyển dự phòng. Vì vậy bạn cứ đi tiếp qua khe núi, hào sâu hay mỏm đá cao — đồng hành sẽ tự làm đường theo.
- **Tự đào xuyên tường chắn đường:** khi đường tới chỗ bạn bị chặn mà **không có lối vòng** (pathfinding bỏ cuộc), nó không đứng nhìn tường nữa mà **đào thẳng qua bằng đúng dụng cụ**. Block ở tầm chân đào trước, rồi tới tầm đầu; mỗi block mất thời gian theo độ cứng và tốc độ dụng cụ, có vung tay, hạt và âm thanh như người chơi. Dụng cụ được chọn theo chất liệu: **rìu** cho gỗ/log, **cúp** cho đá và quặng (đúng bậc: đá → sắt → kim cương), **xẻng** cho đất/cát/sỏi/đất sét/tuyết, còn cây cỏ/hoa thì đấm tay. Nếu túi chưa có dụng cụ phù hợp, nó **tự chế** từ log/đá/sắt/kim cương như khi làm việc. Đào xong **nhặt sạch drop** và dụng cụ mòn dần. Nó chỉ đào khi thật sự bí đường: có lối vòng thì vẫn đi bộ, bậc cao 1 block thì nhảy lên, và **không đụng** vào bedrock/barrier, nước/lava, block cạnh lava, rương/lò/sign (block entity) hay cửa — gặp mấy thứ đó nó quay lại cách cũ (bắc cầu, đặt block leo, dịch chuyển). Đang đánh nhau hoặc máu thấp thì vẫn ưu tiên chiến đấu/rút lui trước.
- **Bơi lặn như người chơi:** khi ngập đầu (hoặc khi chính bạn đang lặn), nó thật sự **lặn xuống theo độ sâu của bạn** chứ không trôi nổi trên mặt nước. Nó bơi về phía bạn, giữ độ sâu quanh chân bạn, quạt nước và đạp chân; sắp hết oxy thì tự ngoi lên, có bọt nước và tiếng bơi. Nếu bạn bơi mà nó bị bỏ lại quá xa, nó dịch chuyển xuống ngay cạnh bạn trong nước. Ở mọi chế độ, nó vẫn nổi lên khi sắp chết đuối; nước nông chỉ ngang chân thì nó đi bộ bình thường, không "bơi" giả.
- **Tự thoát khỏi hố sâu:** nếu bị rơi xuống hố có tường kín bốn phía hoặc hố rộng 2×2 mà mép trên cao hơn chân ít nhất 2 block (hố đào khi khai thác, hố sâu 3–8 block cũng được), nó không đứng chờ dịch chuyển. Có bậc cao 1 block sẵn thì nhảy lên; không có thì **đào block ngang tầm đầu** bằng đúng dụng cụ để biến tường thành bậc thang, hoặc **đặt block ngay dưới chân** để tự nâng mình lên từng block khi trong túi có block. Nó chỉ coi là bị kẹt khi không còn đường đi bộ tới chỗ bạn, nên đứng cạnh tường hay bậc đá bình thường không bị xử lý nhầm. Kẹt quá lâu mà không có block/dụng cụ nào dùng được thì nó quay về cạnh bạn để không mắc kẹt vĩnh viễn. Áp dụng cả khi đang Đứng Yên.
- **Kẹt dưới nước phải lên bờ:** khi bị kẹt trong nước sâu mà bạn đứng trên bờ, nó bơi tới bờ gần nhất và **trèo lên** nếu mặt bờ ngang hoặc chỉ cao hơn mặt nước 1 block. Bờ cao hơn thì nó **đặt block dưới chân** để nâng dần khỏi mặt nước rồi bước lên bờ; không có block thì nổi lên lấy hơi và tiếp tục tìm chỗ lên thấp hơn. Việc thoát hiểm này chạy ưu tiên trên mọi mệnh lệnh đi theo/làm việc, chỉ nhường khi đang chiến đấu, rút lui hay ngủ.
- **Câu cá:** chọn **Đi Câu Cá** khi ở gần sông/hồ. Đồng hành tìm mặt nước thoáng, đi tới bờ, lấy cần câu có sẵn hoặc tự chế từ 3 que + 2 dây. Nó quăng phao đỏ nổi trên mặt nước, chờ 5–13 giây rồi giật: cá tuyết, cá hồi, cá nhiệt đới, cá nóc, rác (da, xương, dây, que, bát, mực) và hiếm hơn là vỏ nautilus/name tag. Mỗi lần bắt tốn 1 độ bền cần câu; hết cần câu mà còn nguyên liệu thì tự chế tiếp. Thiếu dây thì nhắc bạn đưa thêm.
- **Xây chỗ trú:** dựng **nhà kiểu nhà dân làng 5×5**: tường cao 2 block, **cửa mở 1×2 ở giữa bức tường quay về phía bạn**, **3 cửa sổ** ở tầng trên của ba bức tường còn lại, **mái dốc bậc thang** (diềm mái 5×5, gác mái 3×5 và sống mái 5 block — tổng 45 block mái). Toàn bộ nhà cần **72 block**; sàn dùng mặt đất có sẵn. Nó xây **chậm như người chơi thật**: đi bộ tới chỗ đứng ngoài phạm vi ngôi nhà, nhìn vào đúng ô, vung tay rồi **đặt đúng một block**, nghỉ 5–12 tick mới đặt block tiếp theo và nghỉ 14–27 tick khi chuyển lên tầng mái mới — không bao giờ dựng xong trong vài tick. Nó đứng ngoài trước khi xây tường để không tự nhốt mình; thiếu block thì tự nhặt/đi lấy hoặc hỏi bạn trên chat. Xong nhà, vị trí được lưu làm "nhà" và nó quay về đó khi rảnh.
- **Thông minh khi làm việc:** nếu chủ nhân đi xa hơn 32 block, nó tạm gác việc để chạy theo; gần lại thì tiếp tục. Khi có quái áp sát trong 12 block, bị tấn công hoặc máu thấp, nó bỏ nhiệm vụ để đánh trả/rút lui ăn hồi máu trước rồi mới làm tiếp.
- **Nhiệm vụ phụ:** tuần tra đi vòng các điểm quanh mốc; canh gác đứng trong 3 block quanh mốc và xoay người quan sát; khám phá đi tới điểm ngẫu nhiên trong 24 block; về nhà đi tới chỗ trú và báo khi tới nơi.
- **Ngủ:** chọn **Đi ngủ** (hoặc ở chế độ Đứng Yên khi trời tối) — nó tìm giường trong 16 block quanh nhà/mình, đi tới và nằm ngủ thật. Đang ngủ mà bạn đổi mệnh lệnh hoặc giao việc thì nó tỉnh dậy ngay; trời sáng thì tự thức và chào buổi sáng.
- **Rương:** **Dùng rương** — đi tới rương gần nhất, đọc tối đa 6 stack đầu cho bạn nghe, rồi tự cất bớt khối xây dựng nếu đang giữ quá 32. Không lấy đồ của người khác khi chưa xin phép.
- **Lò nung:** **Dùng lò nung** — tìm lò gần nhất, mỗi 40 tick nấu một quặng (sắt/vàng/đồng) bằng than, than củi hoặc gỗ ván, có khói và tiếng lò; xong báo số quặng đã nấu.
- **Đấu tập (PvP):** `pvp với tôi` bật chế độ đấu nhẹ: đuổi theo bạn, đánh 1 máu mỗi 25 tick, **tự dừng khi máu bạn ≤ 6** và chúc mừng bạn thắng. `dừng pvp` tắt ngay; đổi mệnh lệnh cũng tắt.
- **Tự bảo vệ:** khi máu tụt dưới 40% mà có quái trong 24 block, nó tự rút lui, ăn hồi máu rồi quay lại chiến đấu (xem mục **Rút lui, ăn hồi máu rồi tiếp tục chiến**).
- **Lưu dữ liệu:** mệnh lệnh, độ đói, túi đồ, chủ nhân, tên, ngôn ngữ chat, **tính cách**, **6 lượt hội thoại gần nhất**, nhà đã xây, bàn chế tạo và danh sách loại vật phẩm nó từng tự kiếm đều lưu vào NBT — giữ nguyên khi đổi ô, cất rương hay qua chiều không gian khác.
- **HUD:** khi ở gần (24 block), góc trái trên màn hình hiện tên, **trạng thái AI**, mệnh lệnh, độ đói và máu.

## Hiển thị

Bạn đồng hành dùng model người chơi chuẩn (Steve) với texture riêng trong `assets/companion/textures/entity/companion.png`. Tên hiển thị khi bạn ở trong 16 block. **Giáp đang mặc được vẽ chồng lên model** bằng lớp giáp vanilla, nên bộ giáp trong túi đồ của nó cũng thấy được trên người.

## Build và test

```bash
./gradlew build          # đóng gói jar
./gradlew runGametest    # 92 bài kiểm thử tự động phía server (luôn chạy trên world sạch)
./gradlew runVisualTest  # client QA chính, chụp ảnh 01–28 vào build/visual-qa/screenshots
./gradlew runManagerTest # QA bảng quản lý: ảnh 29–32
./gradlew runStorageTest # QA rương và quyền lấy đồ: ảnh 33–37
./gradlew runFarmTest    # QA nông trại tự tưới: ảnh 38–39
./gradlew runShelterTest # QA nhà dân làng xây chậm: ảnh 40-shelter-house.png
./gradlew runRanchTest   # QA NPC cầm lúa mì, cho bò ăn trong chuồng: ảnh 41-ranch-pen.png
```

Jar nằm ở `build/libs/Companion-1.21.1-1.0.4.jar`.

Bộ test gồm 92 bài: mệnh lệnh mặc định, lưu NBT, ăn uống, chặt cây, thu hoạch và trồng lại lúa, gieo hạt, bảo vệ chủ nhân, dịch chuyển an toàn, phát hiện lava, trứng triệu hồi, túi đầy, tự chế rìu, tự chế cúp đá, yêu cầu cúp sắt cho quặng kim cương, đào bậc thang, đặt block leo xuống vực, **bắc cầu qua hố bằng block trong túi**, **đặt block dưới chân để leo lên**, **theo chủ qua hố 3 block mà không dịch chuyển**, **leo lên mỏm đá cao 3 block bằng 2 block tự đặt**, **tự thoát hố 2 block bằng đặt block dưới chân**, **tự thoát hố 2 block bằng đào bậc ngang tầm đầu**, **rơi xuống hố sâu 4 block rồi tự đặt block leo ra**, **thoát hố rộng 2×2 bằng block tự đặt**, **trèo từ nước sâu lên bờ ngang mặt nước**, **đặt block để lên bờ cao hơn mặt nước**, bơi về phía chủ nhân, **lặn xuống đúng độ sâu của chủ nhân**, dịch chuyển vào nước khi chủ đang bơi, tự chế cần câu, bắt cá vào túi, tự đi tới bờ nước để câu, đổi tên + ngôn ngữ lưu NBT, **để trống tên thì bốc tên ngẫu nhiên mới và hiện trên đầu**, tự rèn kiếm gỗ khi Chiến Đấu, nhận lựa chọn chat khi xin tài nguyên/rương, **xây nhà dân làng 5×5 chậm từng block, đúng cửa 1×2, 3 cửa sổ và mái dốc 45 block**, nhặt đồ bạn ném ra, **Chặt Cây tay không đấm log rồi tự chế rìu**, **Đào Đá chặt cây lấy gỗ rồi tự chế cúp**, **hiểu lệnh Việt/Anh (pvp, tìm hoa, `obsidian`, `kim cương`, `oak log`, tuần tra, ngồi)**, **bộ nhớ hội thoại giới hạn 6 lượt**, **máy trạng thái AI phản ánh mệnh lệnh/nhiệm vụ/đấu tập**, **nhiệm vụ tìm block chọn đúng trạng thái đào/thu thập**, **tính cách lưu qua NBT**, **tìm kiếm danh mục chức năng lọc dần không dấu**, **tự chọn mảnh giáp tốt nhất cho từng ô và cất mảnh cũ vào túi**, **tự mặc trọn bộ giáp dù đang Đứng Yên không có mệnh lệnh**, **bị thương thì chạy xa, ăn hồi máu rồi quay lại chiến đấu đúng mục tiêu cũ**, **lệnh hàng loạt tới đúng mọi NPC của mình và bỏ qua NPC người khác**, **xếp hàng đúng khoảng cách, thẳng hàng và quay mặt về chủ**, **chia vòng tròn đều không chồng lên nhau**, **danh sách quản lý mang đúng tên/nhiệm vụ/máu/đói**, **Đứng Yên thật sự không đi dạo**, **4 NPC spawn cùng lúc nhận 4 tên ngẫu nhiên khác nhau, hiện trên đầu**, **quái áp sát tự chuyển sang chiến đấu mà không đổi mệnh lệnh**, **Không Chiến Đấu vẫn bỏ qua quái đứng gần**, **tường đất bị đào bằng xẻng và nhặt đất**, **tường đá không bị đào khi chỉ có xẻng**, **quặng kim cương đòi đúng bậc cúp sắt**, **bị nhốt trong hộp đất tự đào đường ra chỗ chủ** và **đào xuyên bức tường đất rộng 5 block trong hành lang kín để tới chỗ chủ**, **hiểu lệnh chăn nuôi Việt/Anh**, **cho bò ăn lúa mì thật và sinh ra bê**, **lọc đàn 8 bò xuống đúng 6 con**, **dụ bò đi qua cổng rồi đóng lại**, **xây chuồng chậm từng block**, **chế dây kéo, dắt bò vào chuồng và thu lại dây**, **không dụ khi thiếu cả thức ăn lẫn dây**, **bò và lợn trong cùng chuồng dùng đúng lúa mì/cà rốt**, **ra ngoài thu hoạch lúa mì rồi quay vào cho sinh sản**, **creeper áp sát kích hoạt chiến đấu**, **chủ bị đánh thì đồng minh gần đó hỗ trợ**, và **người chơi đánh chủ bị phản công, NPC thụ động hoặc ngoài bán kính 10 block không bị gọi vào**.

Visual QA chụp ảnh: nhân vật, bảng mệnh lệnh, đổi mệnh lệnh, góc nhìn thứ ba, HUD khi đói/đã ăn, **rìu tự chế hiện trên tay**, câu cá, kho đồ, xây chỗ trú, **tab Khác**, **tab Khác có lọc `hoa`**, **câu trả lời chat**, **đồng hành lặn dưới nước cùng bạn**, **cầu cobblestone tự đặt bắc qua hào sâu**, **đồng hành mặc trọn bộ giáp kim cương**, **đang rút lui ăn hồi máu giữa trận**, **quay lại đánh tiếp với 14/20 máu**, **bảng quản lý C với 3 đồng hành đang làm 3 nhiệm vụ khác nhau**, **hộp đổi tên ngay trong bảng quản lý**, **3 đồng hành xếp hàng trước mặt chủ**, **4 đồng hành mới spawn với 4 tên ngẫu nhiên khác nhau trên đầu**, **đang trồng trọt tự quay sang đánh husk (HUD đổi sang Fighting)**, **tự đào hầm 1×2 xuyên tường đất bằng xẻng gỗ, đất rơi được nhặt dưới chân**, **tự đặt block dưới chân để thoát khỏi hố 2 block (hố trống còn lại sau lưng)**, **bảng quản lý đủ 5 dòng**, **kho đồ và cất tài nguyên vào rương**, **xin phép lấy đồ trong rương**, **nông trại tự tưới** và **nhà dân làng 5×5 hoàn chỉnh nhìn từ góc tây nam (`40-shelter-house.png`)**. Ảnh chăn nuôi **NPC cầm lúa mì, bò có hạt trái tim trong chuồng hàng rào** ở `41-ranch-pen.png`. Ảnh nằm trong `build/visual-qa/screenshots` (22–28 là quản lý, tên ngẫu nhiên, tự vệ, đào tường và thoát hố; 29–41 là các chế độ QA riêng).


## Cập nhật quản lý và làm việc

- Nhấn **C** mở bảng quản lý. **Gọi tất cả về** dừng công việc và gọi cả nhóm về theo bạn.
- **Hàng 5 NPC** xếp tối đa 5 NPC mỗi hàng; NPC dư đứng ở hàng tiếp theo, các cột thẳng nhau. Ví dụ 12 NPC thành các hàng 5–5–2.
- Mỗi NPC có nút **Lệnh** để chọn riêng mọi nhiệm vụ (kể cả đào sắt), cùng các nút **Gọi**, **Xếp**, **Yên**, **Tên**, **Theo**.
- Chặt cây giữ danh sách thân và nhánh chéo, tự kê block từ túi/gỗ thu được để chặt tiếp trên cao, dọn lá cản đầu, rồi thu lại cột kê và xuống đất.
- Đào mỏ giữ nguyên block đang đào đến khi vỡ, đào tiếp bậc thang/hầm và từng block trong mạch quặng. AI thoát hố không còn kéo thợ mỏ ra khỏi đường hầm đang đào. Lệnh đào mỏ/chặt cây tiếp tục trong phạm vi quản lý 512 block, vượt giới hạn 40 block cũ để chủ có thể chờ trên mặt đất.


## Rương tài nguyên và đào mỏ (1.0.1)

- **Cất vào rương** ở bảng lệnh riêng, bảng quản lý C (cả nhóm hoặc trong nút **Lệnh** của từng NPC), tab Khác và lệnh `/companion store` / `cất tài nguyên`.
- Mỗi lần gọi, NPC chọn lại rương/thùng gần **người chơi** nhất trong 32 block, đi tới rồi cất tài nguyên. NPC giữ công cụ, giáp và tối đa 8 món ăn; rương đầy thì đồ chưa cất vẫn ở túi NPC.
- NPC lưu vị trí rương, chiều thế giới và số lượng từng loại vật phẩm đã cất vào NBT, nên thoát/vào lại thế giới vẫn nhớ. Khi thiếu vật liệu chế rìu/cúp, block để xây/leo hoặc thức ăn, NPC đi lấy lại phần đã gửi.
- **Đồ người chơi cất luôn phải hỏi trước**, kể cả cùng loại NPC từng nhặt. Bấm **[Cho phép]** hoặc **[Không]** trong chat. Mỗi lần cho phép chỉ mở đúng loại và số lượng đang hỏi, đúng NPC; không cấp quyền lấy cả rương. Đồ bị lấy ra bên ngoài làm giảm phần ghi nhận của NPC trước.
- Quặng chỉ được phát hiện qua tầm nhìn thật, không nhìn xuyên đá. Khi thấy một khối, NPC đào lần lượt cả mạch nối nhau, bao gồm nhánh chéo, và phá vật cản trước khi lấy quặng phía sau.
- Nếu đang đào mà **100 tick (5 giây)** không di chuyển và không có tiến độ đập block, NPC chuyển sang phá vật cản an toàn phía trước/xung quanh hoặc dọn đầu để thoát. Đang đập block có tiến độ hoặc chờ người chơi cho phép lấy đồ không tính là mắc kẹt.

Kiểm tra rương và giao diện: `./gradlew runGametest`, `./gradlew runStorageTest`. Ảnh GUI và câu hỏi xin phép ở `build/visual-qa/screenshots/33`–`36`.


## Auto và farm tự chuẩn bị (1.0.2)

- Chọn **Auto** ở bảng lệnh NPC, **C → Lệnh → Auto**, hoặc `/companion auto` / `tự động`. NPC tự chọn việc phù hợp (làm vườn, chặt cây, đào quặng đã thấy, câu cá khi có cần) hoặc đi khám phá/tuần tra ngẫu nhiên.
- Vùng Auto có bán kính ngang **100 block quanh vị trí bật Auto**, lưu qua lần vào game. NPC quay vào vùng khi bị đẩy ra rìa; đổi sang Theo/Đứng/việc cụ thể để kết thúc Auto. Auto cho phép hoàn thành cây/mạch quặng đang làm trước khi đổi việc.
- **Farm** tự thu hoạch cây chín có sẵn, trồng lại và kiếm hạt bằng cách phá cỏ. NPC cũng tìm rương có hạt/nguyên liệu; phần của người chơi vẫn phải bấm cho phép trước.
- Khi hết hạt, NPC có thể đổi **1 lúa mì → 1 hạt lúa mì**, **1 củ dền → 1 hạt củ dền**. Cà rốt và khoai tây dùng trực tiếp để trồng. Mỗi lần đổi đều trừ nông sản thật.
- Để mở vườn mới, NPC tự chế cuốc và bàn chế tạo từ gỗ; kiếm **3 thỏi sắt** để chế xô. Có quặng sắt thô thì chế lò nung bằng **8 cobblestone**, bỏ quặng và nhiên liệu thật vào lò, chờ nung xong rồi lấy đúng phần mình nấu.
- NPC đi múc nguồn nước gần đó, mang về một khoảnh đất bằng **5×5**, đào ô tưới ở giữa, đặt nước, cuốc đất và gieo. NPC dùng lại xô rỗng, chờ cây lớn theo cơ chế Minecraft rồi thu hoạch/trồng tiếp; không tự tăng tuổi cây.
- Nếu quanh đó chưa có hạt, gỗ, sắt, nước hoặc đất phù hợp, NPC báo vật liệu còn thiếu và dùng nguồn gần đó/rương được phép; không tạo tài nguyên miễn phí.

Kiểm tra vòng đời farm: `./gradlew runFarmTest`. Ảnh bảng lệnh có Auto và vườn NPC tự dựng: `build/visual-qa/screenshots/38-auto-farm-controls.png`, `39-autonomous-irrigated-garden.png`.

## Chăn nuôi và hỗ trợ chiến đấu (1.0.4)

Bật bằng **tab Khác → Chăn nuôi**, `/companion ranch`, hoặc chat `chăn nuôi` / `nuôi gia súc` / `raise animals`. Đây là nhiệm vụ phụ, không phải mode mới; HUD hiện **Chăn nuôi / Raising animals**.

- NPC tìm gia súc và chuồng trong khoảng 24 block. Chuồng có sẵn phải là vùng sàn kín, có cổng hàng rào và đủ chỗ. Nếu chưa có, NPC dựng vòng hàng rào **7×7 gồm 23 hàng rào + 1 cổng**, dùng đồ thật trong túi hoặc tự chế từ gỗ ván/gậy. Nó đi tới vị trí, nhìn, vung tay và đặt **một block mỗi lần**, nghỉ 4–8 tick; không dựng tức thì.
- NPC **cầm thức ăn mà con vật chấp nhận**: bò/cừu dùng lúa mì, lợn dùng cà rốt/khoai tây/củ dền, gà dùng hạt. Khi thiếu, NPC tìm cây trồng chín/cỏ hoặc nguồn rương; đồ của người chơi vẫn cần xin phép. Không có thức ăn lẫn dây thì đi kiếm trước, không điều khiển con vật vào chuồng giả.
- Có chuồng rồi: mở cổng, đi sát con vật, dụ bằng thức ăn hoặc dùng dây kéo, đi bộ đưa vào và đóng cổng lại. Dây có sẵn được dùng; thiếu thì chế bằng **4 dây (string) + 1 slime ball**. Dắt xong tháo và thu dây để dùng lại. NPC và con vật **di chuyển bằng navigation/vật lý**, không dịch chuyển để giả lập dắt vật nuôi.
- NPC ra khỏi chuồng khi cần kiếm thức ăn, rồi quay vào cho ăn từng con bằng đúng món, trừ **một item thật mỗi lần**. Hai con cùng loài vào trạng thái yêu và sinh con theo cơ chế vanilla; không tự tạo con non, không bỏ qua thời gian lớn lên hoặc cooldown sinh sản.
- Khi có **hơn 6 con trưởng thành**, NPC đánh bớt bằng kiếm (tay không nếu thiếu kiếm), nhặt đồ rơi và dừng ở **6 con trưởng thành**. Không giết con non; do đó tổng số tính cả con non có thể tạm lớn hơn 6.
- Zombie và **creeper** tiến gần đều kích hoạt chiến đấu. Bất kỳ kẻ nào đánh chủ — kể cả người chơi khác — bị nhắm vào. NPC gọi các đồng hành khác cách mình **không quá 10 block theo khoảng cách thật**, nhưng không ép NPC thụ động, đang ngủ hoặc đang rút lui vào trận, và không gọi một NPC đánh chính chủ của nó. Xong trận giữ nguyên nhiệm vụ cũ.

Kiểm tra: `./gradlew runGametest`, `./gradlew runRanchTest`; ảnh `build/visual-qa/screenshots/41-ranch-pen.png`.
