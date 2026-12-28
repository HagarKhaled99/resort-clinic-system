// Texts of the hotel front desk in the reception's language (clinical feedback: "select the interface language").
// English and Arabic (Egyptian resort staff). Arabic is shown right-to-left.
export const HOTEL_LANGUAGES = [['en', 'English'], ['ar', 'العربية']];

const en = {
  title: 'Hotel front desk', signOut: 'Sign out', language: 'Language',
  intro: 'A check-in here opens the guest\'s room login automatically. Hotel and clinic data are separate: from the clinic you only see its statistics, never a medical record.',
  allHotels: 'Sunrise Resort · Coral Bay Hotel · Desert Rose Hotel – central system',
  checkInTitle: 'Check in a guest', checkIn: 'Check in', hotel: 'Hotel', roomNumber: 'Room number', arrival: 'Arrival', departure: 'Departure',
  roomPassword: 'Room password chosen by the guest (empty = a temporary one is made)',
  email: 'E-mail of the main guest (optional – for the password and forgot-password codes)',
  mainGuest: 'Main guest (adult – the room is booked for them)', othersTitle: 'Others in the room',
  othersHint: 'Partner, children, friends… Everybody in the room shares the room login. Children under 18 get the main guest as parent.',
  addPerson: 'Add a person', removePerson: 'Remove', person: 'Person', child: 'Child', guests: 'Guests',
  clinicNote: 'The clinic gets nothing at check-in. It can only ask for the name and room number; everything else the patient tells the clinic.',
  roomsTitle: 'Rooms', occupied: 'Occupied', vacant: 'Vacant', all: 'All', status: 'Status',
  room: 'Room', guest: 'Guest', checkInCol: 'Check-in', checkOut: 'Check out', newPassword: 'New password',
  noRooms: 'No rooms in this list.', otherRooms: 'Any other room number works too – its login is made at the first check-in.',
  employeeTitle: 'Register a resort employee', registerEmployee: 'Register employee',
  employeeHint: 'Employees are not in a hotel room: they sign in to the clinic app with their phone number.',
  tabDashboard: 'Dashboard', tabDesk: 'Front desk', passwordRequests: 'Password requests waiting',
  dashboardEyebrow: 'HOTEL FIGURES', dashboardTitle: 'Hotel dashboard', month: 'Month', print: 'Print',
  loading: 'Loading the hotel figures…', noConnection: 'The hotel figures could not be loaded. Try again in a moment.',
  keyFigures: 'Key figures', guestsHint: 'stayed this month', arrivals: 'Arrivals', departures: 'Departures', thisMonth: 'this month',
  roomNights: 'Room nights', roomsUsed: 'rooms used', guestsPerDay: 'Guests per night', byNationality: 'Guests by nationality',
  nationality: 'Nationality', nights: 'Nights', noGuests: 'No guests in this month.',
  clinic: {
    title: 'Clinic statistics', intro: 'The clinic\'s month for the whole resort. Counts only – no names and no medical records.',
    loading: 'Loading the clinic figures…', failed: 'The clinic figures could not be loaded. Try again in a moment.',
    // report / rooms: the English texts of the clinic's own page (MonthlyReport, RoomStats)
  },
  privacyNote: 'Hotel figures: the hotel\'s own check-in data. From the clinic the hotel sees only these statistics – no names, records or diagnoses.',
  locale: 'en-GB',
};

const ar = {
  title: 'مكتب الاستقبال', signOut: 'تسجيل الخروج', language: 'اللغة',
  intro: 'تسجيل الدخول هنا يفتح حساب غرفة الضيف في تطبيق العيادة تلقائيًا. بيانات الفندق والعيادة منفصلة: من العيادة تظهر الإحصائيات فقط، ولا يظهر أي ملف طبي.',
  allHotels: 'صن رايز ريزورت · كورال باي · ديزرت روز – النظام المركزي',
  checkInTitle: 'تسجيل وصول ضيف', checkIn: 'تسجيل الوصول', hotel: 'الفندق', roomNumber: 'رقم الغرفة', arrival: 'الوصول', departure: 'المغادرة',
  roomPassword: 'كلمة مرور الغرفة التي اختارها الضيف (فارغة = كلمة مؤقتة)',
  email: 'البريد الإلكتروني للضيف الرئيسي (اختياري – لكلمة المرور ورموز نسيان كلمة المرور)',
  mainGuest: 'الضيف الرئيسي (بالغ – الغرفة محجوزة باسمه)', othersTitle: 'باقي المقيمين في الغرفة',
  othersHint: 'الزوج أو الزوجة، الأطفال، الأصدقاء… الجميع يستخدم حساب الغرفة نفسه. الأطفال تحت 18 سنة يتبعون الضيف الرئيسي كولي أمر.',
  addPerson: 'إضافة شخص', removePerson: 'حذف', person: 'شخص', child: 'طفل', guests: 'الضيوف',
  clinicNote: 'لا تحصل العيادة على شيء عند تسجيل الوصول. يمكنها فقط معرفة الاسم ورقم الغرفة، وباقي البيانات يعطيها المريض للعيادة بنفسه.',
  roomsTitle: 'الغرف', occupied: 'مشغولة', vacant: 'فارغة', all: 'الكل', status: 'الحالة',
  room: 'الغرفة', guest: 'الضيف', checkInCol: 'الوصول', checkOut: 'تسجيل المغادرة', newPassword: 'كلمة مرور جديدة',
  noRooms: 'لا توجد غرف في هذه القائمة.', otherRooms: 'يمكن استخدام أي رقم غرفة آخر – يُنشأ حسابها عند أول تسجيل وصول.',
  employeeTitle: 'تسجيل موظف في المنتجع', registerEmployee: 'تسجيل الموظف',
  employeeHint: 'الموظفون لا يسكنون في غرف الفندق: يسجلون الدخول إلى تطبيق العيادة برقم الهاتف.',
  tabDashboard: 'لوحة المعلومات', tabDesk: 'مكتب الاستقبال', passwordRequests: 'طلبات كلمة مرور في الانتظار',
  dashboardEyebrow: 'أرقام الفندق', dashboardTitle: 'لوحة معلومات الفندق', month: 'الشهر', print: 'طباعة',
  loading: 'جارٍ تحميل أرقام الفندق…', noConnection: 'تعذّر تحميل أرقام الفندق. حاول مرة أخرى بعد قليل.',
  keyFigures: 'الأرقام الرئيسية', guestsHint: 'أقاموا هذا الشهر', arrivals: 'الوصول', departures: 'المغادرة', thisMonth: 'هذا الشهر',
  roomNights: 'ليالي الغرف', roomsUsed: 'غرف مستخدمة', guestsPerDay: 'النزلاء كل ليلة', byNationality: 'النزلاء حسب الجنسية',
  nationality: 'الجنسية', nights: 'الليالي', noGuests: 'لا يوجد نزلاء في هذا الشهر.',
  clinic: {
    title: 'إحصائيات العيادة', intro: 'أرقام العيادة لهذا الشهر في المنتجع كله. أعداد فقط – بدون أسماء أو ملفات طبية.',
    loading: 'جارٍ تحميل أرقام العيادة…', failed: 'تعذّر تحميل أرقام العيادة. حاول مرة أخرى بعد قليل.',
    report: {
      keyFigures: 'أرقام العيادة الرئيسية', totalCases: 'إجمالي الزيارات', differentPatients: 'مرضى مختلفون',
      followUps: 'متابعات تمت', missed: 'فائتة', emergencies: 'الطوارئ', reportedThisMonth: 'بلاغات هذا الشهر',
      guestsStaff: 'ضيوف / موظفون', casesByType: 'الزيارات حسب نوع المريض',
      perDay: 'زيارات العيادة كل يوم', perDayHint: 'كل زيارات العيادة هذا الشهر',
      byClassification: 'الزيارات حسب التصنيف', byClassificationHint: 'العدد والنسبة من كل الزيارات',
      byNationality: 'الزيارات حسب الجنسية', share: 'النسبة من كل الزيارات', casesUnit: 'زيارة',
      placeOfStay: 'مكان الإقامة', patientType: 'نوع المريض (ضيف / موظف / من خارج الفندق)',
      topMedicines: 'أكثر الأدوية صرفًا', units: 'الوحدات', cases: 'الزيارات', group: 'المجموعة',
      noVisits: 'لا توجد زيارات للعيادة في هذا الشهر. تظهر الرسوم بعد أول زيارة.', noMedicines: 'لم تُصرف أدوية في هذا الشهر.',
    },
    rooms: {
      title: 'الإحصائيات حسب الغرفة',
      hint: 'تُحسب كل زيارة وحالة طوارئ وموعد للغرفة التي كان المريض يقيم فيها في ذلك اليوم. طوارئ من ليس له غرفة أو ملف في العيادة تظهر في الإجمالي بالأعلى فقط. أعداد فقط – بدون أسماء أو تشخيصات.',
      loading: 'جارٍ تحميل الغرف…', failed: 'تعذّر تحميل أرقام الغرف.', none: 'لا يوجد مرضى من غرف الفندق هذا الشهر.',
      find: 'ابحث عن غرفة', allRooms: 'كل الغرف', room: 'الغرفة', hotel: 'الفندق',
      patients: 'المرضى', visits: 'الزيارات', emergencies: 'الطوارئ', appointments: 'المواعيد', missed: 'الفائتة',
    },
  },
  privacyNote: 'أرقام الفندق من بيانات تسجيل الوصول الخاصة به. لا يرى الفندق من العيادة إلا هذه الإحصائيات – بدون أسماء أو ملفات أو تشخيصات.',
  locale: 'ar-EG',
};

export const HOTEL_TEXT = { en, ar };
