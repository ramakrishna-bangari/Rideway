import React, { useState, useEffect } from 'react';
import { adminApi } from '../api/admin';
import {
  Users,
  Car,
  Activity,
  AlertCircle,
  Search,
  RefreshCw,
  Eye,
  X,
} from 'lucide-react';

export const AdminDashboard = () => {
  const [activeTab, setActiveTab] = useState('drivers');
  const [driverFilter, setDriverFilter] = useState('ALL');

  const [analytics, setAnalytics] = useState(null);
  const [drivers, setDrivers] = useState([]);
  const [riders, setRiders] = useState([]);
  const [rides, setRides] = useState([]);
  const [selectedProfile, setSelectedProfile] = useState(null);

  const [loading, setLoading] = useState(true);
  const [actionLoadingId, setActionLoadingId] = useState(null);
  const [searchTerm, setSearchTerm] = useState('');
  const [driverPage, setDriverPage] = useState(1);
  const [riderPage, setRiderPage] = useState(1);
  const adminPageSize = 8;

  const getVehicleIcon = (vehicleType) => {
    const type = (vehicleType || '').toUpperCase();
    if (type.includes('MOTO') || type.includes('BIKE')) return '🏍️';
    if (type.includes('CAB') || type.includes('CAR')) return '🚗';
    return '🛺';
  };

  const loadData = async (isInitial = false) => {
    if (isInitial) {
      setLoading(true);
    }
    try {
      const [analyticsRes, driversRes, ridersRes, ridesRes] = await Promise.allSettled([
        adminApi.getAnalytics(),
        adminApi.getDrivers(),
        adminApi.getRiders(),
        adminApi.getRides(),
      ]);

      if (analyticsRes.status === 'fulfilled' && analyticsRes.value) {
        setAnalytics(analyticsRes.value);
      } else if (analyticsRes.status === 'rejected') {
        console.warn('Analytics request failed:', analyticsRes.reason?.response?.status || analyticsRes.reason?.message);
      }
      if (driversRes.status === 'fulfilled' && driversRes.value) {
        const raw = Array.isArray(driversRes.value) ? driversRes.value : driversRes.value?.content || [];
        setDrivers(Array.from(new Map(raw.map((d) => [d.id, d])).values()));
      } else if (driversRes.status === 'rejected') {
        console.warn('Drivers request failed:', driversRes.reason?.response?.status || driversRes.reason?.message);
      }
      if (ridersRes.status === 'fulfilled' && ridersRes.value) {
        const raw = Array.isArray(ridersRes.value) ? ridersRes.value : ridersRes.value?.content || [];
        setRiders(Array.from(new Map(raw.map((r) => [r.id, r])).values()));
      } else if (ridersRes.status === 'rejected') {
        console.warn('Riders request failed:', ridersRes.reason?.response?.status || ridersRes.reason?.message);
      }
      if (ridesRes.status === 'fulfilled' && ridesRes.value) {
        const raw = Array.isArray(ridesRes.value) ? ridesRes.value : ridesRes.value?.content || [];
        setRides(Array.from(new Map(raw.map((r) => [r.id || r.rideId, r])).values()));
      } else if (ridesRes.status === 'rejected') {
        console.warn('Rides request failed:', ridesRes.reason?.response?.status || ridesRes.reason?.message);
      }
    } catch (err) {
      console.warn('Admin load error:', err);
    } finally {
      if (isInitial) {
        setLoading(false);
      }
    }
  };

  useEffect(() => {
    loadData(true);
    const interval = setInterval(() => {
      loadData(false);
    }, 5000);
    return () => clearInterval(interval);
  }, []);

  const handleVerifyDriver = async (driverId, status) => {
    setActionLoadingId(driverId);
    try {
      await adminApi.updateDriverVerification(driverId, status);
      setDrivers((prev) =>
        prev.map((d) => (d.id === driverId ? { ...d, verificationStatus: status } : d))
      );
      setSelectedProfile((prev) =>
        prev && prev.data?.id === driverId
          ? { ...prev, data: { ...prev.data, verificationStatus: status } }
          : prev
      );

      const updatedAnalytics = await adminApi.getAnalytics();
      setAnalytics(updatedAnalytics);
    } catch (err) {
      alert(err.response?.data?.message || 'Failed to update driver verification');
    } finally {
      setActionLoadingId(null);
    }
  };

  const handleToggleRiderActive = async (riderId, currentActive) => {
    setActionLoadingId(riderId);
    try {
      await adminApi.updateRiderStatus(riderId, !currentActive);
      setRiders((prev) =>
        prev.map((r) => (r.id === riderId ? { ...r, active: !currentActive } : r))
      );
      setSelectedProfile((prev) =>
        prev && prev.data?.id === riderId
          ? { ...prev, data: { ...prev.data, active: !currentActive } }
          : prev
      );
    } catch (err) {
      alert(err.response?.data?.message || 'Failed to toggle rider status');
    } finally {
      setActionLoadingId(null);
    }
  };

  const handleToggleDriverActive = async (driverId, currentActive) => {
    setActionLoadingId(driverId);
    try {
      await adminApi.updateDriverStatus(driverId, !currentActive);
      setDrivers((prev) =>
        prev.map((d) => (d.id === driverId ? { ...d, active: !currentActive } : d))
      );
      setSelectedProfile((prev) =>
        prev && prev.data?.id === driverId
          ? { ...prev, data: { ...prev.data, active: !currentActive } }
          : prev
      );
    } catch (err) {
      alert(err.response?.data?.message || 'Failed to toggle driver status');
    } finally {
      setActionLoadingId(null);
    }
  };

  const getDriverTripStats = (driver) => {
    if (!driver) return { completed: 0, cancelled: 0, total: 0 };
    const targetId = String(driver.id || '').toLowerCase();
    const targetPhone = String(driver.phone || '').toLowerCase();
    const targetName = String(driver.fullName || '').toLowerCase();
    const matched = rides.filter((r) => {
      return (
        (r.driverId && String(r.driverId).toLowerCase() === targetId) ||
        (r.driverPhone && targetPhone && String(r.driverPhone).toLowerCase() === targetPhone) ||
        (r.driverName && targetName && String(r.driverName).toLowerCase() === targetName)
      );
    });
    return {
      completed: matched.filter((r) => r.status === 'COMPLETED').length,
      cancelled: matched.filter((r) => r.status === 'CANCELLED').length,
      total: matched.length,
    };
  };

  const getRiderTripStats = (rider) => {
    if (!rider) return { completed: 0, cancelled: 0, total: 0 };
    const targetId = String(rider.id || '').toLowerCase();
    const targetPhone = String(rider.phone || '').toLowerCase();
    const targetName = String(rider.fullName || '').toLowerCase();
    const matched = rides.filter((r) => {
      return (
        (r.riderId && String(r.riderId).toLowerCase() === targetId) ||
        (r.riderPhone && targetPhone && String(r.riderPhone).toLowerCase() === targetPhone) ||
        (r.riderName && targetName && String(r.riderName).toLowerCase() === targetName) ||
        (riders.length === 1)
      );
    });
    return {
      completed: matched.filter((r) => r.status === 'COMPLETED').length,
      cancelled: matched.filter((r) => r.status === 'CANCELLED').length,
      total: matched.length,
    };
  };

  const filteredDrivers = drivers.filter((d) => {
    const matchesFilter = driverFilter === 'ALL' || d.verificationStatus === driverFilter;
    const matchesSearch =
      searchTerm === '' ||
      d.fullName?.toLowerCase().includes(searchTerm.toLowerCase()) ||
      d.email?.toLowerCase().includes(searchTerm.toLowerCase()) ||
      d.phone?.includes(searchTerm) ||
      d.licenseNumber?.toLowerCase().includes(searchTerm.toLowerCase());
    return matchesFilter && matchesSearch;
  });

  const totalDriverPages = Math.max(1, Math.ceil(filteredDrivers.length / adminPageSize));
  const paginatedDrivers = filteredDrivers.slice((driverPage - 1) * adminPageSize, driverPage * adminPageSize);

  const totalRiderPages = Math.max(1, Math.ceil(riders.length / adminPageSize));
  const paginatedRiders = riders.slice((riderPage - 1) * adminPageSize, riderPage * adminPageSize);

  const completedRidesCount = rides.filter((r) => r.status === 'COMPLETED').length;
  const cancelledRidesCount = rides.filter((r) => r.status === 'CANCELLED').length;

  const activeStats = selectedProfile
    ? selectedProfile.type === 'driver'
      ? getDriverTripStats(selectedProfile.data)
      : getRiderTripStats(selectedProfile.data)
    : { completed: 0, cancelled: 0, total: 0 };

  return (
    <div className="min-h-screen bg-gray-50 dark:bg-[#121212] text-gray-900 dark:text-white transition-colors pb-16">
      <div className="w-full max-w-[1600px] mx-auto px-4 sm:px-6 lg:px-8 xl:px-10 py-8 space-y-6">

        <div className="flex flex-col sm:flex-row sm:items-center justify-between gap-4">
          <div>
            <h1 className="text-2xl sm:text-3xl font-black tracking-tight text-gray-900 dark:text-white">
              Admin Dashboard
            </h1>
            <p className="text-sm text-gray-500 dark:text-neutral-400 mt-1">
              Manage drivers, riders, and platform rides.
            </p>
          </div>

          <button
            onClick={() => loadData(true)}
            disabled={loading}
            className="flex items-center gap-2 px-4 py-2.5 rounded-xl border border-gray-300 dark:border-neutral-700 bg-white dark:bg-[#1e1e1e] text-sm font-semibold hover:bg-gray-50 dark:hover:bg-neutral-800 transition shadow-xs"
          >
            <RefreshCw className={`w-4 h-4 ${loading ? 'animate-spin' : ''}`} />
            <span>Refresh</span>
          </button>
        </div>

        <div className="grid grid-cols-2 lg:grid-cols-4 gap-4 sm:gap-6">
          <div className="bg-white dark:bg-[#1e1e1e] p-6 rounded-2xl border border-gray-200 dark:border-neutral-800 shadow-sm">
            <div className="flex items-center justify-between text-gray-400 mb-2">
              <span className="text-xs font-bold uppercase tracking-wider">Total Passengers</span>
              <Users className="w-5 h-5" />
            </div>
            <p className="text-3xl sm:text-4xl font-black">{analytics?.totalRiders ?? riders.length}</p>
            <span className="text-xs text-emerald-500 font-semibold">Registered riders</span>
          </div>

          <div className="bg-white dark:bg-[#1e1e1e] p-6 rounded-2xl border border-gray-200 dark:border-neutral-800 shadow-sm">
            <div className="flex items-center justify-between text-gray-400 mb-2">
              <span className="text-xs font-bold uppercase tracking-wider">Total Drivers</span>
              <Car className="w-5 h-5" />
            </div>
            <p className="text-3xl sm:text-4xl font-black">{analytics?.totalDrivers ?? drivers.length}</p>
            <span className="text-xs text-blue-500 font-semibold">
              {analytics?.activeDrivers ?? 0} currently online
            </span>
          </div>

          <div className="bg-white dark:bg-[#1e1e1e] p-6 rounded-2xl border border-gray-200 dark:border-neutral-800 shadow-sm">
            <div className="flex items-center justify-between text-amber-500 mb-2">
              <span className="text-xs font-bold uppercase tracking-wider">Pending Verification</span>
              <AlertCircle className="w-5 h-5" />
            </div>
            <p className="text-3xl sm:text-4xl font-black text-amber-500">
              {analytics?.pendingVerifications ??
                drivers.filter((d) => d.verificationStatus === 'PENDING').length}
            </p>
            <span className="text-xs text-neutral-400 font-medium">Requires review</span>
          </div>

          <div className="bg-white dark:bg-[#1e1e1e] p-6 rounded-2xl border border-gray-200 dark:border-neutral-800 shadow-sm">
            <div className="flex items-center justify-between text-emerald-500 mb-2">
              <span className="text-xs font-bold uppercase tracking-wider">Platform Rides</span>
              <Activity className="w-5 h-5" />
            </div>
            <p className="text-3xl sm:text-4xl font-black">{analytics?.totalRides ?? rides.length}</p>
            <div className="flex items-center gap-1.5 text-xs font-semibold mt-1">
              <span className="text-emerald-600 dark:text-emerald-400 font-bold">{completedRidesCount} completed</span>
              <span className="text-gray-300 dark:text-neutral-600">•</span>
              <span className="text-red-500 dark:text-red-400 font-bold">{cancelledRidesCount} cancelled</span>
            </div>
          </div>
        </div>

        <div className="flex items-center gap-2 border-b border-gray-200 dark:border-neutral-800 pb-3">
          <button
            onClick={() => setActiveTab('drivers')}
            className={`px-4 py-2.5 rounded-xl text-sm font-bold transition ${
              activeTab === 'drivers'
                ? 'bg-black text-white dark:bg-white dark:text-black shadow-xs'
                : 'text-gray-500 dark:text-neutral-400 hover:text-black dark:hover:text-white hover:bg-gray-100 dark:hover:bg-neutral-800'
            }`}
          >
            Drivers ({drivers.length})
          </button>

          <button
            onClick={() => setActiveTab('riders')}
            className={`px-4 py-2.5 rounded-xl text-sm font-bold transition ${
              activeTab === 'riders'
                ? 'bg-black text-white dark:bg-white dark:text-black shadow-xs'
                : 'text-gray-500 dark:text-neutral-400 hover:text-black dark:hover:text-white hover:bg-gray-100 dark:hover:bg-neutral-800'
            }`}
          >
            Riders ({riders.length})
          </button>
        </div>

        {activeTab === 'drivers' && (
          <div className="space-y-4">
            <div className="flex flex-col sm:flex-row items-center justify-between gap-3">
              <div className="flex items-center gap-2">
                {['ALL', 'PENDING', 'APPROVED', 'REJECTED'].map((st) => (
                  <button
                    key={st}
                    onClick={() => setDriverFilter(st)}
                    className={`px-3.5 py-1.5 rounded-lg text-xs font-bold transition ${
                      driverFilter === st
                        ? 'bg-neutral-900 text-white dark:bg-neutral-200 dark:text-black'
                        : 'bg-white dark:bg-[#1e1e1e] text-gray-600 dark:text-neutral-400 border border-gray-200 dark:border-neutral-800 hover:bg-gray-50'
                    }`}
                  >
                    {st}
                  </button>
                ))}
              </div>

              <div className="relative w-full sm:w-72">
                <Search className="w-4 h-4 text-gray-400 absolute left-3.5 top-3" />
                <input
                  type="text"
                  placeholder="Search driver by name, phone, license..."
                  value={searchTerm}
                  onChange={(e) => setSearchTerm(e.target.value)}
                  className="w-full bg-white dark:bg-[#1e1e1e] border border-gray-200 dark:border-neutral-800 rounded-xl pl-10 pr-4 py-2 text-sm text-gray-900 dark:text-white placeholder-gray-400 focus:outline-none"
                />
              </div>
            </div>

            <div className="bg-white dark:bg-[#1e1e1e] rounded-2xl border border-gray-200 dark:border-neutral-800 overflow-hidden shadow-sm">
              <div className="overflow-x-auto">
                <table className="w-full text-left">
                  <thead className="bg-gray-50 dark:bg-neutral-900 border-b border-gray-200 dark:border-neutral-800 text-gray-400 uppercase font-bold text-xs tracking-wider">
                    <tr>
                      <th className="py-3.5 px-6">Driver Partner</th>
                      <th className="py-3.5 px-6">Contact Info</th>
                      <th className="py-3.5 px-6">Driving License</th>
                      <th className="py-3.5 px-6">Trips Activity</th>
                      <th className="py-3.5 px-6">Status</th>
                      <th className="py-3.5 px-6">Account Active</th>
                      <th className="py-3.5 px-6 text-right whitespace-nowrap">Verification Action</th>
                    </tr>
                  </thead>
                  <tbody className="divide-y divide-gray-100 dark:divide-neutral-800 text-sm">
                    {filteredDrivers.length === 0 ? (
                      <tr>
                        <td colSpan={7} className="py-12 text-center text-gray-400 text-sm">
                          No drivers match the current filter or search criteria.
                        </td>
                      </tr>
                    ) : (
                      paginatedDrivers.map((driver) => {
                        const stats = getDriverTripStats(driver);
                        return (
                          <tr key={driver.id} className="hover:bg-gray-50/50 dark:hover:bg-neutral-800/40">
                            <td
                              onClick={() => setSelectedProfile({ type: 'driver', data: driver })}
                              className="py-4 px-6 font-bold flex items-center gap-3 cursor-pointer group"
                            >
                              <div className="w-10 h-10 rounded-full bg-neutral-200 dark:bg-neutral-800 flex items-center justify-center font-bold text-sm group-hover:scale-105 transition-transform overflow-hidden shrink-0">
                                {driver.profilePictureUrl ? (
                                  <img src={driver.profilePictureUrl} alt={driver.fullName} className="w-full h-full object-cover" />
                                ) : (
                                  driver.fullName ? driver.fullName[0].toUpperCase() : 'D'
                                )}
                              </div>
                              <div>
                                <p className="font-bold text-gray-900 dark:text-white text-sm group-hover:underline flex items-center gap-1.5">
                                  <span>{driver.fullName}</span>
                                  <Eye className="w-3.5 h-3.5 text-gray-400 opacity-0 group-hover:opacity-100 transition-opacity" />
                                </p>
                                <p className="text-xs text-gray-400 font-mono">{driver.id?.slice(0, 8)}...</p>
                              </div>
                            </td>
                            <td className="py-4 px-6">
                              <p className="text-gray-900 dark:text-white text-sm font-medium">{driver.email}</p>
                              <p className="text-xs text-gray-400 font-mono mt-0.5">{driver.phone || '—'}</p>
                            </td>
                            <td className="py-4 px-6 font-mono font-semibold text-sm">
                              {driver.licenseNumber || 'PENDING_UPLOAD'}
                            </td>
                            <td className="py-4 px-6 whitespace-nowrap">
                              <div className="flex items-center gap-1.5 text-xs font-semibold">
                                <span className="text-emerald-600 dark:text-emerald-400 font-bold">{stats.completed} completed</span>
                                <span className="text-gray-300 dark:text-neutral-600">•</span>
                                <span className="text-gray-500 font-medium">{stats.total} total</span>
                              </div>
                            </td>
                            <td className="py-4 px-6">
                              <span
                                className={`inline-block px-2.5 py-1 rounded-full text-xs font-extrabold uppercase ${
                                  driver.verificationStatus === 'APPROVED'
                                    ? 'bg-emerald-100 dark:bg-emerald-950/60 text-emerald-800 dark:text-emerald-400'
                                    : driver.verificationStatus === 'REJECTED'
                                    ? 'bg-red-100 dark:bg-red-950/60 text-red-800 dark:text-red-400'
                                    : 'bg-amber-100 dark:bg-amber-950/60 text-amber-800 dark:text-amber-400'
                                }`}
                              >
                                {driver.verificationStatus || 'PENDING'}
                              </span>
                            </td>
                            <td className="py-4 px-6">
                              <button
                                onClick={() => handleToggleDriverActive(driver.id, driver.active ?? true)}
                                disabled={actionLoadingId === driver.id}
                                className={`px-3 py-1 rounded-lg text-xs font-bold ${
                                  driver.active ?? true
                                    ? 'bg-emerald-100 text-emerald-800 dark:bg-emerald-950/60 dark:text-emerald-400'
                                    : 'bg-neutral-200 text-neutral-600 dark:bg-neutral-800 dark:text-neutral-400'
                                }`}
                              >
                                {driver.active ?? true ? 'Active' : 'Suspended'}
                              </button>
                            </td>
                            <td className="py-4 px-6 text-right whitespace-nowrap">
                              <div className="flex items-center justify-end gap-2 flex-nowrap whitespace-nowrap">
                                <button
                                  onClick={() => setSelectedProfile({ type: 'driver', data: driver })}
                                  className="px-3 py-1.5 rounded-lg border border-gray-200 dark:border-neutral-700 hover:bg-gray-100 dark:hover:bg-neutral-800 text-xs font-bold transition flex items-center gap-1 shrink-0"
                                >
                                  <Eye className="w-3.5 h-3.5" />
                                  <span>View</span>
                                </button>
                                {driver.verificationStatus === 'PENDING' && (
                                  <>
                                    <button
                                      onClick={() => handleVerifyDriver(driver.id, 'APPROVED')}
                                      disabled={actionLoadingId === driver.id}
                                      className="px-3.5 py-1.5 rounded-lg bg-emerald-600 hover:bg-emerald-500 text-white font-bold text-xs transition shrink-0"
                                    >
                                      Approve
                                    </button>
                                    <button
                                      onClick={() => handleVerifyDriver(driver.id, 'REJECTED')}
                                      disabled={actionLoadingId === driver.id}
                                      className="px-3.5 py-1.5 rounded-lg bg-red-600 hover:bg-red-500 text-white font-bold text-xs transition shrink-0"
                                    >
                                      Reject
                                    </button>
                                  </>
                                )}
                                {driver.verificationStatus === 'REJECTED' && (
                                  <button
                                    onClick={() => handleVerifyDriver(driver.id, 'APPROVED')}
                                    disabled={actionLoadingId === driver.id}
                                    className="px-3.5 py-1.5 rounded-lg bg-emerald-600 hover:bg-emerald-500 text-white font-bold text-xs transition shrink-0"
                                  >
                                    Approve
                                  </button>
                                )}
                              </div>
                            </td>
                          </tr>
                        );
                      })
                    )}
                  </tbody>
                </table>
              </div>

              {totalDriverPages > 1 && (
                <div className="flex items-center justify-between p-4 border-t border-gray-100 dark:border-neutral-800 text-xs">
                  <span className="text-gray-500 font-medium">
                    Page <strong className="text-gray-900 dark:text-white">{driverPage}</strong> of <strong className="text-gray-900 dark:text-white">{totalDriverPages}</strong>
                  </span>
                  <div className="flex items-center gap-2">
                    <button
                      type="button"
                      onClick={() => setDriverPage((p) => Math.max(1, p - 1))}
                      disabled={driverPage === 1}
                      className="px-3 py-1.5 rounded-xl border border-gray-200 dark:border-neutral-700 font-bold transition disabled:opacity-40"
                    >
                      Previous
                    </button>
                    <button
                      type="button"
                      onClick={() => setDriverPage((p) => Math.min(totalDriverPages, p + 1))}
                      disabled={driverPage === totalDriverPages}
                      className="px-3 py-1.5 rounded-xl border border-gray-200 dark:border-neutral-700 font-bold transition disabled:opacity-40"
                    >
                      Next
                    </button>
                  </div>
                </div>
              )}
            </div>
          </div>
        )}

        {activeTab === 'riders' && (
          <div className="bg-white dark:bg-[#1e1e1e] rounded-2xl border border-gray-200 dark:border-neutral-800 overflow-hidden shadow-sm">
            <div className="overflow-x-auto">
              <table className="w-full text-left">
                <thead className="bg-gray-50 dark:bg-neutral-900 border-b border-gray-200 dark:border-neutral-800 text-gray-400 uppercase font-bold text-xs tracking-wider">
                  <tr>
                    <th className="py-3.5 px-6">Passenger Name</th>
                    <th className="py-3.5 px-6">Email Address</th>
                    <th className="py-3.5 px-6">Phone Number</th>
                    <th className="py-3.5 px-6">Trips Activity</th>
                    <th className="py-3.5 px-6">Account Status</th>
                    <th className="py-3.5 px-6 text-right whitespace-nowrap">Access Controls</th>
                  </tr>
                </thead>
                <tbody className="divide-y divide-gray-100 dark:divide-neutral-800 text-sm">
                  {riders.length === 0 ? (
                    <tr>
                      <td colSpan={6} className="py-12 text-center text-gray-400 text-sm">
                        No registered riders found.
                      </td>
                    </tr>
                  ) : (
                    paginatedRiders.map((r) => {
                      const stats = getRiderTripStats(r);
                      return (
                        <tr key={r.id} className="hover:bg-gray-50/50 dark:hover:bg-neutral-800/40">
                          <td
                            onClick={() => setSelectedProfile({ type: 'rider', data: r })}
                            className="py-4 px-6 font-bold flex items-center gap-3 cursor-pointer group"
                          >
                            <div className="w-10 h-10 rounded-full bg-blue-100 dark:bg-blue-950/60 text-blue-800 dark:text-blue-400 flex items-center justify-center font-bold text-sm group-hover:scale-105 transition-transform overflow-hidden shrink-0">
                              {r.profilePictureUrl ? (
                                <img src={r.profilePictureUrl} alt={r.fullName} className="w-full h-full object-cover" />
                              ) : (
                                r.fullName ? r.fullName[0].toUpperCase() : 'R'
                              )}
                            </div>
                            <div>
                              <p className="font-bold text-gray-900 dark:text-white text-sm group-hover:underline flex items-center gap-1.5">
                                <span>{r.fullName}</span>
                                <Eye className="w-3.5 h-3.5 text-gray-400 opacity-0 group-hover:opacity-100 transition-opacity" />
                              </p>
                              <p className="text-xs text-gray-400 font-mono">{r.id?.slice(0, 8)}...</p>
                            </div>
                          </td>
                          <td className="py-4 px-6 text-sm font-medium">{r.email}</td>
                          <td className="py-4 px-6 font-mono text-sm">{r.phone || '—'}</td>
                          <td className="py-4 px-6 whitespace-nowrap">
                            <div className="flex items-center gap-1.5 text-xs font-semibold">
                              <span className="text-emerald-600 dark:text-emerald-400 font-bold">{stats.completed} completed</span>
                              <span className="text-gray-300 dark:text-neutral-600">•</span>
                              <span className="text-red-500 dark:text-red-400 font-bold">{stats.cancelled} cancelled</span>
                            </div>
                          </td>
                          <td className="py-4 px-6">
                            <span
                              className={`inline-block px-2.5 py-1 rounded-full text-xs font-extrabold uppercase ${
                                r.active ?? true
                                  ? 'bg-emerald-100 text-emerald-800 dark:bg-emerald-950/60 dark:text-emerald-400'
                                  : 'bg-red-100 text-red-800 dark:bg-red-950/60 dark:text-red-400'
                              }`}
                            >
                              {r.active ?? true ? 'Active' : 'Suspended'}
                            </span>
                          </td>
                          <td className="py-4 px-6 text-right whitespace-nowrap">
                            <div className="flex items-center justify-end gap-2 flex-nowrap whitespace-nowrap">
                              <button
                                onClick={() => setSelectedProfile({ type: 'rider', data: r })}
                                className="px-3 py-1.5 rounded-lg border border-gray-200 dark:border-neutral-700 hover:bg-gray-100 dark:hover:bg-neutral-800 text-xs font-bold transition flex items-center gap-1 shrink-0"
                              >
                                <Eye className="w-3.5 h-3.5" />
                                <span>View</span>
                              </button>
                              <button
                                onClick={() => handleToggleRiderActive(r.id, r.active ?? true)}
                                disabled={actionLoadingId === r.id}
                                className={`px-3.5 py-1.5 rounded-lg text-xs font-bold transition shrink-0 ${
                                  r.active ?? true
                                    ? 'bg-red-100 hover:bg-red-200 text-red-800 dark:bg-red-950/60 dark:text-red-400'
                                    : 'bg-emerald-100 hover:bg-emerald-200 text-emerald-800 dark:bg-emerald-950/60 dark:text-emerald-400'
                                }`}
                              >
                                {r.active ?? true ? 'Suspend Access' : 'Reactivate'}
                              </button>
                            </div>
                          </td>
                        </tr>
                      );
                    })
                  )}
                </tbody>
              </table>
            </div>

            {totalRiderPages > 1 && (
              <div className="flex items-center justify-between p-4 border-t border-gray-100 dark:border-neutral-800 text-xs">
                <span className="text-gray-500 font-medium">
                  Page <strong className="text-gray-900 dark:text-white">{riderPage}</strong> of <strong className="text-gray-900 dark:text-white">{totalRiderPages}</strong>
                </span>
                <div className="flex items-center gap-2">
                  <button
                    type="button"
                    onClick={() => setRiderPage((p) => Math.max(1, p - 1))}
                    disabled={riderPage === 1}
                    className="px-3 py-1.5 rounded-xl border border-gray-200 dark:border-neutral-700 font-bold transition disabled:opacity-40"
                  >
                    Previous
                  </button>
                  <button
                    type="button"
                    onClick={() => setRiderPage((p) => Math.min(totalRiderPages, p + 1))}
                    disabled={riderPage === totalRiderPages}
                    className="px-3 py-1.5 rounded-xl border border-gray-200 dark:border-neutral-700 font-bold transition disabled:opacity-40"
                  >
                    Next
                  </button>
                </div>
              </div>
            )}
          </div>
        )}

        {selectedProfile && (
          <div className="fixed inset-0 z-50 flex items-center justify-center p-4 bg-black/60 backdrop-blur-xs animate-in fade-in duration-200">
            <div className="relative w-full max-w-xl bg-white dark:bg-[#1e1e1e] rounded-3xl border border-gray-200 dark:border-neutral-800 shadow-2xl p-6 sm:p-8 overflow-hidden space-y-6">
              <div className="flex items-start justify-between">
                <div className="flex items-center gap-4">
                  {selectedProfile.data.profilePictureUrl ? (
                    <img
                      src={selectedProfile.data.profilePictureUrl}
                      alt={selectedProfile.data.fullName}
                      className="w-20 h-20 rounded-3xl object-cover shadow-sm border border-gray-200 dark:border-neutral-700 shrink-0"
                    />
                  ) : (
                    <div className={`w-20 h-20 rounded-3xl flex items-center justify-center font-black text-2xl shadow-xs border shrink-0 ${
                      selectedProfile.type === 'driver'
                        ? 'bg-amber-100 dark:bg-amber-950/60 text-amber-800 dark:text-amber-400 border-amber-200 dark:border-amber-900'
                        : 'bg-blue-100 dark:bg-blue-950/60 text-blue-800 dark:text-blue-400 border-blue-200 dark:border-blue-900'
                    }`}>
                      {selectedProfile.data.fullName ? selectedProfile.data.fullName[0].toUpperCase() : 'U'}
                    </div>
                  )}
                  <div>
                    <div className="flex items-center gap-2">
                      <h2 className="text-xl font-black text-gray-950 dark:text-white">
                        {selectedProfile.data.fullName || 'Unnamed'}
                      </h2>
                      <span className={`text-[10px] font-extrabold uppercase px-2 py-0.5 rounded-full ${
                        selectedProfile.type === 'driver'
                          ? 'bg-amber-100 text-amber-800 dark:bg-amber-950/60 dark:text-amber-400'
                          : 'bg-blue-100 text-blue-800 dark:bg-blue-950/60 dark:text-blue-400'
                      }`}>
                        {selectedProfile.type === 'driver' ? 'Driver Partner' : 'Passenger / Rider'}
                      </span>
                    </div>
                    <p className="text-xs text-gray-400 font-mono mt-0.5">
                      ID: {selectedProfile.data.id}
                    </p>
                  </div>
                </div>
                <button
                  onClick={() => setSelectedProfile(null)}
                  className="p-2 rounded-xl text-gray-400 hover:text-black dark:hover:text-white hover:bg-gray-100 dark:hover:bg-neutral-800 transition"
                >
                  <X className="w-5 h-5" />
                </button>
              </div>

              <div className="grid grid-cols-1 sm:grid-cols-2 gap-3.5 text-xs">
                <div className="p-3.5 rounded-2xl bg-gray-50 dark:bg-neutral-900/60 border border-gray-100 dark:border-neutral-800/80 space-y-1">
                  <p className="text-gray-400 uppercase font-bold text-[10px] tracking-wider">Email Address</p>
                  <p className="font-semibold text-gray-900 dark:text-white break-all text-sm">
                    {selectedProfile.data.email || '—'}
                  </p>
                </div>

                <div className="p-3.5 rounded-2xl bg-gray-50 dark:bg-neutral-900/60 border border-gray-100 dark:border-neutral-800/80 space-y-1">
                  <p className="text-gray-400 uppercase font-bold text-[10px] tracking-wider">Phone Number</p>
                  <p className="font-semibold text-gray-900 dark:text-white text-sm font-mono">
                    {selectedProfile.data.phone || '—'}
                  </p>
                </div>

                <div className="p-3.5 rounded-2xl bg-gray-50 dark:bg-neutral-900/60 border border-gray-100 dark:border-neutral-800/80 space-y-1">
                  <p className="text-gray-400 uppercase font-bold text-[10px] tracking-wider">Account Status</p>
                  <span className={`inline-block px-2.5 py-0.5 rounded-full font-extrabold text-[11px] uppercase ${
                    selectedProfile.data.active ?? true
                      ? 'bg-emerald-100 text-emerald-800 dark:bg-emerald-950/60 dark:text-emerald-400'
                      : 'bg-red-100 text-red-800 dark:bg-red-950/60 dark:text-red-400'
                  }`}>
                    {selectedProfile.data.active ?? true ? 'Active' : 'Suspended'}
                  </span>
                </div>

                <div className="p-3.5 rounded-2xl bg-gray-50 dark:bg-neutral-900/60 border border-gray-100 dark:border-neutral-800/80 space-y-1">
                  <p className="text-gray-400 uppercase font-bold text-[10px] tracking-wider">Registered Since</p>
                  <p className="font-semibold text-gray-900 dark:text-white text-sm">
                    {selectedProfile.data.createdAt
                      ? new Date(selectedProfile.data.createdAt).toLocaleDateString(undefined, {
                          year: 'numeric',
                          month: 'short',
                          day: 'numeric',
                          hour: '2-digit',
                          minute: '2-digit',
                        })
                      : '—'}
                  </p>
                </div>

                {selectedProfile.type === 'driver' && (
                  <>
                    <div className="p-3.5 rounded-2xl bg-gray-50 dark:bg-neutral-900/60 border border-gray-100 dark:border-neutral-800/80 space-y-1">
                      <p className="text-gray-400 uppercase font-bold text-[10px] tracking-wider">Driving License</p>
                      <p className="font-bold text-gray-900 dark:text-white font-mono text-sm">
                        {selectedProfile.data.licenseNumber || 'PENDING_UPLOAD'}
                      </p>
                    </div>

                    <div className="p-3.5 rounded-2xl bg-gray-50 dark:bg-neutral-900/60 border border-gray-100 dark:border-neutral-800/80 space-y-1">
                      <p className="text-gray-400 uppercase font-bold text-[10px] tracking-wider">Verification Status</p>
                      <span className={`inline-block px-2.5 py-0.5 rounded-full font-extrabold text-[11px] uppercase ${
                        selectedProfile.data.verificationStatus === 'APPROVED'
                          ? 'bg-emerald-100 text-emerald-800 dark:bg-emerald-950/60 dark:text-emerald-400'
                          : selectedProfile.data.verificationStatus === 'REJECTED'
                          ? 'bg-red-100 text-red-800 dark:bg-red-950/60 dark:text-red-400'
                          : 'bg-amber-100 text-amber-800 dark:bg-amber-950/60 dark:text-amber-400'
                      }`}>
                        {selectedProfile.data.verificationStatus || 'PENDING'}
                      </span>
                    </div>

                    <div className="p-3.5 rounded-2xl bg-gray-50 dark:bg-neutral-900/60 border border-gray-100 dark:border-neutral-800/80 space-y-1">
                      <p className="text-gray-400 uppercase font-bold text-[10px] tracking-wider">Vehicle Type</p>
                      <p className="font-bold text-gray-900 dark:text-white text-sm flex items-center gap-1.5">
                        <span>{getVehicleIcon(selectedProfile.data.vehicleType)}</span>
                        <span>{selectedProfile.data.vehicleType || 'AUTO'}</span>
                      </p>
                    </div>

                    <div className="p-3.5 rounded-2xl bg-gray-50 dark:bg-neutral-900/60 border border-gray-100 dark:border-neutral-800/80 space-y-1">
                      <p className="text-gray-400 uppercase font-bold text-[10px] tracking-wider">Vehicle Number Plate</p>
                      <p className="font-bold text-gray-900 dark:text-white text-sm font-mono">
                        {selectedProfile.data.vehicleNumber || '—'}
                      </p>
                    </div>
                  </>
                )}

                <div className="grid grid-cols-3 gap-2.5 sm:col-span-2 pt-2 text-center">
                  <div className="p-3 rounded-2xl bg-emerald-50 dark:bg-emerald-950/40 border border-emerald-200 dark:border-emerald-900/60">
                    <p className="text-[10px] font-extrabold uppercase text-emerald-800 dark:text-emerald-400 tracking-wider">Completed</p>
                    <p className="text-xl sm:text-2xl font-black text-emerald-700 dark:text-emerald-300 mt-0.5">{activeStats.completed}</p>
                    <p className="text-[10px] text-emerald-600 font-medium">Finished trips</p>
                  </div>
                  <div className="p-3 rounded-2xl bg-red-50 dark:bg-red-950/40 border border-red-200 dark:border-red-900/60">
                    <p className="text-[10px] font-extrabold uppercase text-red-800 dark:text-red-400 tracking-wider">Cancelled</p>
                    <p className="text-xl sm:text-2xl font-black text-red-700 dark:text-red-300 mt-0.5">{activeStats.cancelled}</p>
                    <p className="text-[10px] text-red-600 font-medium">Cancelled trips</p>
                  </div>
                  <div className="p-3 rounded-2xl bg-gray-50 dark:bg-neutral-900 border border-gray-200 dark:border-neutral-800">
                    <p className="text-[10px] font-extrabold uppercase text-gray-500 tracking-wider">Total Rides</p>
                    <p className="text-xl sm:text-2xl font-black text-gray-900 dark:text-white mt-0.5">{activeStats.total}</p>
                    <p className="text-[10px] text-gray-400 font-medium">Platform total</p>
                  </div>
                </div>
              </div>

              <div className="pt-4 border-t border-gray-100 dark:border-neutral-800 flex flex-wrap items-center justify-between gap-3">
                <div className="flex items-center gap-2">
                  {selectedProfile.type === 'driver' ? (
                    <>
                      {selectedProfile.data.verificationStatus === 'PENDING' && (
                        <>
                          <button
                            onClick={() => handleVerifyDriver(selectedProfile.data.id, 'APPROVED')}
                            disabled={actionLoadingId === selectedProfile.data.id}
                            className="px-4 py-2 rounded-xl bg-emerald-600 hover:bg-emerald-500 text-white font-bold text-xs transition shrink-0"
                          >
                            Approve Driver
                          </button>
                          <button
                            onClick={() => handleVerifyDriver(selectedProfile.data.id, 'REJECTED')}
                            disabled={actionLoadingId === selectedProfile.data.id}
                            className="px-4 py-2 rounded-xl bg-red-600 hover:bg-red-500 text-white font-bold text-xs transition shrink-0"
                          >
                            Reject Driver
                          </button>
                        </>
                      )}
                      {selectedProfile.data.verificationStatus === 'REJECTED' && (
                        <button
                          onClick={() => handleVerifyDriver(selectedProfile.data.id, 'APPROVED')}
                          disabled={actionLoadingId === selectedProfile.data.id}
                          className="px-4 py-2 rounded-xl bg-emerald-600 hover:bg-emerald-500 text-white font-bold text-xs transition shrink-0"
                        >
                          Approve Driver
                        </button>
                      )}
                      <button
                        onClick={() => handleToggleDriverActive(selectedProfile.data.id, selectedProfile.data.active ?? true)}
                        disabled={actionLoadingId === selectedProfile.data.id}
                        className={`px-4 py-2 rounded-xl font-bold text-xs transition shrink-0 ${
                          selectedProfile.data.active ?? true
                            ? 'bg-neutral-100 hover:bg-neutral-200 text-neutral-800 dark:bg-neutral-800 dark:text-neutral-300'
                            : 'bg-emerald-100 hover:bg-emerald-200 text-emerald-800 dark:bg-emerald-950/60 dark:text-emerald-400'
                        }`}
                      >
                        {selectedProfile.data.active ?? true ? 'Suspend Access' : 'Reactivate'}
                      </button>
                    </>
                  ) : (
                    <button
                      onClick={() => handleToggleRiderActive(selectedProfile.data.id, selectedProfile.data.active ?? true)}
                      disabled={actionLoadingId === selectedProfile.data.id}
                      className={`px-4 py-2 rounded-xl font-bold text-xs transition shrink-0 ${
                        selectedProfile.data.active ?? true
                          ? 'bg-red-100 hover:bg-red-200 text-red-800 dark:bg-red-950/60 dark:text-red-400'
                          : 'bg-emerald-100 hover:bg-emerald-200 text-emerald-800 dark:bg-emerald-950/60 dark:text-emerald-400'
                      }`}
                    >
                      {selectedProfile.data.active ?? true ? 'Suspend Access' : 'Reactivate'}
                    </button>
                  )}
                </div>

                <button
                  onClick={() => setSelectedProfile(null)}
                  className="px-4 py-2 rounded-xl border border-gray-200 dark:border-neutral-700 hover:bg-gray-100 dark:hover:bg-neutral-800 text-xs font-bold text-gray-700 dark:text-neutral-300 transition shrink-0"
                >
                  Close
                </button>
              </div>
            </div>
          </div>
        )}
      </div>
    </div>
  );
};

export default AdminDashboard;
