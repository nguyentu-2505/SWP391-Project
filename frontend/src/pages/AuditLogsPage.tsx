import React, { useEffect, useState } from 'react';
import { AuditLogService, AuditLog } from '../services/AuditLogService';
import { Shield, Loader2, Clock, Mail } from 'lucide-react';
import toast from 'react-hot-toast';
import { toApiError } from '../services/errorUtils';

const AuditLogsPage: React.FC = () => {
    const [auditLogs, setAuditLogs] = useState<AuditLog[]>([]);
    const [loading, setLoading] = useState(true);

    useEffect(() => {
        const loadFetchAuditLogs = async () => {
            setLoading(true);
            try {
                const allAuditLogs = await AuditLogService.getAllAuditLogs();
                setAuditLogs(allAuditLogs);
            } catch (caught) {
                const err = toApiError(caught);
                console.error('Failed to fetch audit logs:', err);
                const errorMessage = err.response?.data?.message || 'Failed to fetch audit logs.';
                toast.error(errorMessage);
            } finally {
                setLoading(false);
            }
        };
        loadFetchAuditLogs();
    }, []);

    const renderLogDetails = (log: AuditLog) => {
        if (!log.oldValue || !log.newValue) {
            return <span className="text-gray-500">{log.details}</span>;
        }

        try {
            const oldObj = JSON.parse(log.oldValue);
            const newObj = JSON.parse(log.newValue);

            // Find modified fields
            const diffs: { field: string; oldVal: string; newVal: string }[] = [];
            Object.keys(newObj).forEach(key => {
                const oldVal = oldObj[key];
                const newVal = newObj[key];
                if (JSON.stringify(oldVal) !== JSON.stringify(newVal)) {
                    diffs.push({
                        field: key.charAt(0).toUpperCase() + key.slice(1),
                        oldVal: oldVal === null || oldVal === undefined ? 'None' : String(oldVal),
                        newVal: newVal === null || newVal === undefined ? 'None' : String(newVal)
                    });
                }
            });

            if (diffs.length === 0) {
                return <span className="text-gray-400 italic">No visible changes</span>;
            }

            return (
                <div className="mt-1 space-y-1 bg-gray-50 border border-gray-200 rounded-lg p-2 max-w-lg shadow-sm">
                    <div className="text-[10px] font-bold text-gray-400 uppercase tracking-wider mb-1">Configuration Changes</div>
                    <table className="min-w-full divide-y divide-gray-100 text-[11px]">
                        <thead>
                            <tr className="text-gray-400">
                                <th className="text-left font-medium pb-1 w-1/4">Field</th>
                                <th className="text-left font-medium pb-1 w-3/8 text-red-600 bg-red-50/50 px-1.5 rounded">Before</th>
                                <th className="text-left font-medium pb-1 w-3/8 text-green-600 bg-green-50/50 px-1.5 rounded">After</th>
                            </tr>
                        </thead>
                        <tbody className="divide-y divide-gray-100 font-mono">
                            {diffs.map((d, index) => (
                                <tr key={index} className="hover:bg-gray-100/50">
                                    <td className="py-1 font-semibold text-gray-600 align-top">{d.field}</td>
                                    <td className="py-1 text-red-600 bg-red-50/30 px-1.5 rounded break-all align-top line-through">{d.oldVal}</td>
                                    <td className="py-1 text-green-600 bg-green-50/30 px-1.5 rounded break-all align-top font-semibold">{d.newVal}</td>
                                </tr>
                            ))}
                        </tbody>
                    </table>
                </div>
            );
        } catch {
            return <span className="text-gray-500">{log.details}</span>;
        }
    };

    return (
        <div className="container mx-auto">
            <div className="mb-6">
                <h1 className="text-2xl font-bold text-gray-900 flex items-center gap-2">
                    <Shield className="text-blue-600" />
                    Audit Logs
                </h1>
                <p className="text-gray-500 text-sm mt-1">Track all system actions and security events.</p>
            </div>

            {loading ? (
                <div className="flex justify-center items-center py-20">
                    <Loader2 className="animate-spin text-blue-600" size={32} />
                </div>
            ) : auditLogs.length === 0 ? (
                <div className="bg-white rounded-xl shadow-sm border border-gray-100 p-12 text-center">
                    <Shield className="mx-auto h-12 w-12 text-gray-300" />
                    <h3 className="mt-2 text-sm font-semibold text-gray-900">No logs found</h3>
                    <p className="mt-1 text-sm text-gray-500">The audit log is currently empty.</p>
                </div>
            ) : (
                <div className="bg-white shadow-sm rounded-xl border border-gray-100 overflow-hidden">
                    <div className="overflow-x-auto">
                        <table className="min-w-full divide-y divide-gray-200">
                            <thead className="bg-gray-50">
                                <tr>
                                    <th className="px-6 py-3 text-left text-xs font-medium text-gray-500 uppercase tracking-wider">Timestamp</th>
                                    <th className="px-6 py-3 text-left text-xs font-medium text-gray-500 uppercase tracking-wider">User</th>
                                    <th className="px-6 py-3 text-left text-xs font-medium text-gray-500 uppercase tracking-wider">Action</th>
                                    <th className="px-6 py-3 text-left text-xs font-medium text-gray-500 uppercase tracking-wider">Details</th>
                                </tr>
                            </thead>
                            <tbody className="bg-white divide-y divide-gray-200">
                                {auditLogs.map((log) => (
                                    <tr key={log.id} className="hover:bg-gray-50 transition-colors">
                                        <td className="px-6 py-4 whitespace-nowrap">
                                            <div className="flex items-center text-sm text-gray-900">
                                                <Clock size={14} className="mr-2 text-gray-400" />
                                                {new Date(log.timestamp).toLocaleString()}
                                            </div>
                                        </td>
                                        <td className="px-6 py-4 whitespace-nowrap">
                                            <div className="flex items-center text-sm text-gray-900">
                                                <Mail size={14} className="mr-2 text-gray-400" />
                                                {log.userEmail}
                                            </div>
                                        </td>
                                        <td className="px-6 py-4 whitespace-nowrap">
                                            <span className={`px-2 inline-flex text-xs leading-5 font-semibold rounded-full bg-gray-100 text-gray-800 uppercase`}>
                                                {log.action}
                                            </span>
                                        </td>
                                        <td className="px-6 py-4 text-sm">
                                            {renderLogDetails(log)}
                                        </td>
                                    </tr>
                                ))}
                            </tbody>
                        </table>
                    </div>
                </div>
            )}
        </div>
    );
};

export default AuditLogsPage;